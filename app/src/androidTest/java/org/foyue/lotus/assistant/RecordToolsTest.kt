package org.foyue.lotus.assistant

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.foyue.lotus.ask.AgentRegistry
import org.foyue.lotus.ask.CitationResolver
import org.foyue.lotus.core.TimeSource
import org.foyue.lotus.corpus.CorpusStore
import org.foyue.lotus.data.DefaultCategories
import org.foyue.lotus.data.LotusDatabase
import org.foyue.lotus.data.Memory
import org.foyue.lotus.data.CounterSettings
import org.foyue.lotus.data.PracticeId
import org.foyue.lotus.data.PracticeUnit
import org.foyue.lotus.data.RecitationSession
import org.foyue.lotus.data.RecordType
import org.foyue.lotus.data.Repeat
import org.foyue.lotus.feature.journal.Agenda
import org.foyue.lotus.feature.nianfo.RecitationCounter
import org.foyue.lotus.reminder.Reminders
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.ZoneId
import java.time.ZonedDateTime

/** 蓮寶's tools against a real (in-memory) database, through the same Agenda the screens use. */
@RunWith(AndroidJUnit4::class)
class RecordToolsTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val time = TimeSource { ZonedDateTime.of(2026, 10, 25, 9, 0, 0, 0, ZoneId.of("Asia/Shanghai")) }
    private lateinit var db: LotusDatabase

    @Before
    fun open() {
        db = Room.inMemoryDatabaseBuilder(context, LotusDatabase::class.java).build()
    }

    @After
    fun close() = db.close()

    private fun TestScope.setup(counts: RecitationCounter? = null, settings: CounterSettings = CounterSettings()): Pair<RecordTools, Agenda> {
        val corpus = CorpusStore(context)
        val agenda = Agenda(db, corpus, Reminders(context, db.records(), time), time, backgroundScope)
        val tools = RecordTools(
            agenda, db, AgentRegistry(), { null }, CitationResolver(corpus), time,
            counter = flowOf(settings), counts = counts,
        )
        return tools to agenda
    }

    private fun call(name: String, args: String) = ToolCall("c", name, args)

    private fun obj(json: String) = Json.parseToJsonElement(json).jsonObject

    private fun arr(json: String) = Json.parseToJsonElement(json) as JsonArray

    @Test
    fun aNewTodoIsProposedThenWrittenWithItsReminderAndTags() = runTest {
        val (tools, agenda) = setup()
        val c = call(
            RecordTools.CREATE,
            """{"type":"event","title":"陪媽媽看醫生","body":"帶上病歷","date":"2026-10-27","time":"15:00","remind_before_minutes":60,"tags":["家人","#醫院"]}""",
        )
        val p = tools.propose(c)
        assertEquals(Preview.Action.Create, p.action)
        assertEquals("陪媽媽看醫生", p.title)
        assertEquals(15 * 60, p.time)
        assertEquals(60, p.remindBefore)
        assertEquals(listOf("家人", "醫院"), p.tags)
        // Proposing writes nothing.
        assertTrue(db.records().readable(null, null, null, null, 10).isEmpty())

        val result = obj(tools.execute(c))
        assertEquals("done", result["status"]!!.jsonPrimitive.content)
        val saved = agenda.get(result["id"]!!.jsonPrimitive.content)!!
        assertEquals("2026-10-27", saved.date)
        assertEquals(60, saved.remindBefore)
        assertEquals(listOf("家人", "醫院"), agenda.tags(saved.id))
    }

    @Test
    fun aLikelyDuplicateIsPointedOutOnTheCard() = runTest {
        val (tools, _) = setup()
        tools.execute(call(RecordTools.CREATE, """{"type":"event","title":"陪媽媽看醫生","date":"2026-10-27","time":"15:00"}"""))
        val again = tools.propose(call(RecordTools.CREATE, """{"type":"event","title":"看醫生","date":"2026-10-27","time":"15:30"}"""))
        assertEquals(listOf("陪媽媽看醫生 15:00"), again.similar)
        val otherDay = tools.propose(call(RecordTools.CREATE, """{"type":"event","title":"看醫生","date":"2026-10-28"}"""))
        assertTrue(otherDay.similar.isEmpty())
    }

    @Test
    fun aRecordIsFiledUnderTheCategoryTheModelNames() = runTest {
        val (tools, agenda) = setup()
        DefaultCategories.seed(db.openHelper.writableDatabase)
        val c = call(RecordTools.CREATE, """{"type":"event","title":"陪媽媽看醫生","date":"2026-10-27","category":"生活"}""")
        assertEquals("life", tools.propose(c).category)
        val id = obj(tools.execute(c))["id"]!!.jsonPrimitive.content
        assertEquals("life", agenda.get(id)!!.category)
        // The model sees the name back, and can clear it.
        assertEquals("生活", arr(tools.execute(call(RecordTools.QUERY, """{"text":"醫生"}"""))).single().jsonObject["category"]!!.jsonPrimitive.content)
        tools.execute(call(RecordTools.UPDATE, """{"id":"$id","category":""}"""))
        assertNull(agenda.get(id)!!.category)

        try {
            tools.propose(call(RecordTools.CREATE, """{"type":"todo","title":"x","date":"2026-10-27","category":"旅行"}"""))
            fail("accepted an unknown category")
        } catch (e: ToolArgumentException) {
            assertTrue(e.message!!.contains("修行"))
        }
    }

    @Test
    fun removingACategoryKeepsItsRecords() = runTest {
        val (_, agenda) = setup()
        val trip = agenda.addCategory("旅行", "teal")
        val r = agenda.create(RecordType.Event, java.time.LocalDate.of(2026, 11, 2)).copy(title = "朝山", category = trip.id)
        agenda.save(r)
        agenda.deleteCategory(trip.id)
        assertNull(agenda.get(r.id)!!.category)
        assertTrue(agenda.categoriesNow().none { it.id == trip.id })
    }

    @Test
    fun journalSearchFindsTitlesBodiesTagsAndEitherScript() = runTest {
        val (_, agenda) = setup()
        val day = java.time.LocalDate.of(2026, 10, 24)
        agenda.save(agenda.create(RecordType.Event, day).copy(title = "陪媽媽看醫生"), listOf("家人"))
        agenda.save(agenda.create(RecordType.Diary, day).copy(body = "今天讀到「敦倫盡分」，很受觸動"))
        agenda.save(agenda.create(RecordType.Todo, day).copy(title = "完成 100% 的早課"))
        // Typed in simplified, found in traditional; private diaries are the user's own to search.
        assertEquals(listOf("陪媽媽看醫生"), agenda.search(listOf("医生", "醫生")).map { it.title })
        assertEquals(1, agenda.search(listOf("敦倫")).size)
        assertEquals(listOf("陪媽媽看醫生"), agenda.search(listOf("家人")).map { it.title })
        // LIKE wildcards in the query are taken literally.
        assertEquals(listOf("完成 100% 的早課"), agenda.search(listOf("100%")).map { it.title })
        assertTrue(agenda.search(listOf("_")).isEmpty())
    }

    @Test
    fun journalSearchNarrowsToAKindOrACategory() = runTest {
        val (_, agenda) = setup()
        val day = java.time.LocalDate.of(2026, 11, 27)
        val family = agenda.addCategory("家人", "c19")
        agenda.save(agenda.create(RecordType.Event, day).copy(title = "陪媽媽念佛", category = family.id))
        agenda.save(agenda.create(RecordType.Todo, day).copy(title = "買念佛機"))
        agenda.save(agenda.create(RecordType.Diary, day).copy(body = "今天念佛很安靜"))
        assertEquals(3, agenda.search(listOf("念佛")).size)
        assertEquals(listOf("買念佛機"), agenda.search(listOf("念佛"), type = RecordType.Todo).map { it.title })
        assertEquals(listOf("陪媽媽念佛"), agenda.search(listOf("念佛"), category = family.id).map { it.title })
        // Both at once keep only what is both; the words still have to match as before.
        assertTrue(agenda.search(listOf("念佛"), type = RecordType.Todo, category = family.id).isEmpty())
        assertTrue(agenda.search(listOf("早課"), type = RecordType.Diary).isEmpty())
    }

    @Test
    fun rememberingSomethingAboutTheUserWaitsForTheirYes() = runTest {
        val (tools, _) = setup()
        assertTrue(tools.needsConfirmation(RecordTools.REMEMBER))
        val c = call(RecordTools.REMEMBER, """{"text":"  早上六點做早課 "}""")
        val p = tools.propose(c)
        assertEquals(RecordTools.MEMORY, p.type)
        assertEquals("早上六點做早課", p.title)
        // Proposing writes nothing; only the confirmed call does.
        assertTrue(db.memories().allNow().isEmpty())
        assertEquals("done", obj(tools.execute(c))["status"]!!.jsonPrimitive.content)
        val saved = db.memories().allNow().single()
        assertEquals("早上六點做早課", saved.text)
        assertEquals(Memory.SOURCE_ASSISTANT, saved.source)
        try {
            tools.propose(call(RecordTools.REMEMBER, """{"text":"   "}"""))
            fail("accepted an empty memory")
        } catch (e: ToolArgumentException) {
            assertTrue(e.message!!.contains("text"))
        }
    }

    @Test
    fun stickersStayWhereTheyArePutAndCountNothing() = runTest {
        val (_, agenda) = setup()
        val day = java.time.LocalDate.of(2026, 10, 22)
        val s = agenda.addSticker(day, "mala", 1.4f, 0.3f)
        assertEquals(1f, s.x) // kept inside the cell
        val month = agenda.summaries(day.withDayOfMonth(1), day.withDayOfMonth(31)).first()
        assertEquals(listOf("mala"), month[day]!!.stickers.map { it.key })
        // A sticker is only a mark: no recitation, no record.
        assertEquals(0, month[day]!!.recited)
        assertTrue(month[day]!!.occurrences.isEmpty())

        agenda.moveSticker(s.id, day.plusDays(1), 0.5f, 0.5f)
        assertEquals(listOf("mala"), agenda.day(day.plusDays(1)).first().stickers.map { it.key })
        agenda.removeSticker(s.id)
        assertTrue(agenda.day(day.plusDays(1)).first().stickers.isEmpty())
        agenda.restoreSticker(s)
        assertEquals(listOf("mala"), agenda.recentStickers().first())
    }

    @Test
    fun somethingAtATimeIsRemindedUnlessTheUserSaysNot() = runTest {
        val (tools, _) = setup()
        suspend fun remind(args: String) = tools.propose(call(RecordTools.CREATE, args)).remindBefore
        assertEquals(RecordTools.EVENT_REMIND_MINUTES, remind("""{"type":"event","title":"看醫生","date":"2026-10-27","time":"15:00"}"""))
        assertEquals(0, remind("""{"type":"todo","title":"吃藥","date":"2026-10-27","time":"21:00"}"""))
        assertEquals(60, remind("""{"type":"event","title":"看醫生","date":"2026-10-27","time":"15:00","remind_before_minutes":60}"""))
        assertEquals(null, remind("""{"type":"event","title":"看醫生","date":"2026-10-27","time":"15:00","remind_before_minutes":-1}"""))
        assertEquals(null, remind("""{"type":"todo","title":"買菜","date":"2026-10-27"}"""))
    }

    @Test
    fun aReminderNeedsATime() = runTest {
        val (tools, _) = setup()
        try {
            tools.propose(call(RecordTools.CREATE, """{"type":"todo","title":"打電話","date":"2026-10-26","remind_before_minutes":0}"""))
            fail("expected a refusal")
        } catch (e: ToolArgumentException) {
            assertTrue(e.message!!.contains("time"))
        }
    }

    @Test
    fun badDatesAndTypesAreRefusedInWordsTheModelCanFix() = runTest {
        val (tools, _) = setup()
        val bad = listOf(
            """{"type":"todo","title":"x","date":"明天"}""",
            """{"type":"todo","title":"x","date":"2026-10-26","time":"25:00"}""",
            """{"type":"reflection","body":"x","date":"2026-10-26"}""",
            """{"type":"todo","date":"2026-10-26"}""",
            "not json",
        )
        bad.forEach { args ->
            try {
                tools.propose(call(RecordTools.CREATE, args))
                fail("accepted $args")
            } catch (e: ToolArgumentException) {
                assertFalse(e.message.isNullOrBlank())
            }
        }
    }

    @Test
    fun aDiaryIsWrittenAndReadBackLikeAnythingElse() = runTest {
        val (tools, _) = setup()
        val c = call(RecordTools.CREATE, """{"type":"diary","body":"今天讀到「敦倫盡分」很受觸動","date":"2026-10-25"}""")
        tools.execute(c)
        // One switch over what 蓮寶 knows of the user (the user, 12-09): no kind of record is
        // closed to it any more. What it must not do with what it reads is in its instructions.
        assertEquals(1, arr(tools.execute(call(RecordTools.QUERY, """{"text":"敦倫"}"""))).size)
        assertEquals(1, db.records().ofTypeOnNow(RecordType.Diary.id, "2026-10-25").size)
    }

    @Test
    fun withTheSwitchOffNothingOfTheUsersIsReadAndTheToolsAreNotEvenOffered() = runTest {
        val corpus = CorpusStore(context)
        val agenda = Agenda(db, corpus, Reminders(context, db.records(), time), time, backgroundScope)
        val tools = RecordTools(
            agenda, db, AgentRegistry(), { null }, CitationResolver(corpus), time,
            counter = flowOf(CounterSettings()), knowsMe = { false },
        )
        // Writing is not reading: with the switch off 蓮寶 still records what the user asks it to.
        val wrote = tools.execute(call(RecordTools.CREATE, """{"type":"todo","title":"早課","date":"2026-10-25"}"""))
        assertEquals(Outcome.DONE, Outcome.statusOf(wrote))

        val names = tools.specsFor("今天有什麼安排").map { it.name }
        assertFalse(RecordTools.QUERY in names)
        assertFalse(RecordTools.AGENDA in names)
        assertFalse(RecordTools.REMEMBER in names)
        // Asked all the same, it says no and does not read.
        val out = tools.execute(call(RecordTools.QUERY, """{"text":"早課"}"""))
        assertEquals(Outcome.DECLINED, Outcome.statusOf(out))
        // The books are not the user's own words, so they stay open.
        assertTrue(RecordTools.ASK in tools.specsFor("念佛怎麼攝心").map { it.name })
    }

    @Test
    fun updatesShowWhatChangesAndADiaryIsOneOfThem() = runTest {
        val (tools, agenda) = setup()
        val id = obj(tools.execute(call(RecordTools.CREATE, """{"type":"event","title":"週六共修","date":"2026-10-31","time":"19:30"}""")))["id"]!!.jsonPrimitive.content
        val move = call(RecordTools.UPDATE, """{"id":"$id","date":"2026-11-01","time":"","repeat":"weekly"}""")
        val p = tools.propose(move)
        assertEquals("2026-11-01", p.date)
        assertNull(p.time)
        assertEquals(Repeat.Weekly, p.repeat)
        assertEquals(19 * 60 + 30, p.before!!.time)
        assertEquals(id, p.id)
        tools.execute(move)
        assertEquals("2026-11-01", agenda.get(id)!!.date)

        // A diary is a record like any other now (the user, 12-09): 蓮寶 can be asked to delete one,
        // and the user still sees the card before anything goes.
        val diary = agenda.create(RecordType.Diary, time.now().toLocalDate()).copy(body = "今天的事")
        agenda.save(diary)
        val result = obj(tools.execute(call(RecordTools.DELETE, """{"id":"${diary.id}"}""")))
        assertEquals("done", result["status"]!!.jsonPrimitive.content)
        assertNull(agenda.get(diary.id))
    }

    @Test
    fun theBeansOfTheLedgerAreNeverReadHoweverTheyAreAskedFor() = runTest {
        val (tools, agenda) = setup()
        val day = java.time.LocalDate.parse("2026-10-24")
        agenda.addDeed(day, RecordType.Merit, "放生")
        agenda.addDeed(day, RecordType.Fault, "說了重話")
        tools.execute(call(RecordTools.CREATE, """{"type":"note","title":"放生","date":"2026-10-24"}"""))

        // The user's own reckoning of themselves is not 蓮寶's to read (AGENTS.md), and it is kept
        // out by type: the rows used to fall out only because they carried aiReadable 0.
        val all = arr(tools.execute(call(RecordTools.QUERY, """{"from":"2026-10-01","to":"2026-10-25","limit":50}""")))
        assertEquals(listOf("note"), all.map { it.jsonObject["type"]!!.jsonPrimitive.content })
        // Asked for by type, or by the words written on a bean, it is still not there.
        assertEquals(0, arr(tools.execute(call(RecordTools.QUERY, """{"type":"merit"}"""))).size)
        assertEquals(0, arr(tools.execute(call(RecordTools.QUERY, """{"type":"fault"}"""))).size)
        assertEquals(
            listOf("note"),
            arr(tools.execute(call(RecordTools.QUERY, """{"text":"放生"}"""))).map { it.jsonObject["type"]!!.jsonPrimitive.content },
        )
        assertFalse("豆子上的字一個都不出去", tools.execute(call(RecordTools.QUERY, """{"text":"重話"}""")).contains("重話"))
        // Nor is a bean one of the things 蓮寶 is told it may ask for.
        val types = tools.specs.first { it.name == RecordTools.QUERY }.parameters.toString()
        assertFalse(types.contains("merit"))
        assertFalse(types.contains("fault"))
        // And the jars themselves still see every one.
        assertEquals(2, db.records().beans().first().size)
    }

    @Test
    fun ticksATodoOnlyOnADayItOccurs() = runTest {
        val (tools, _) = setup()
        val id = obj(tools.execute(call(RecordTools.CREATE, """{"type":"todo","title":"早課","date":"2026-10-20","repeat":"daily"}""")))["id"]!!.jsonPrimitive.content
        tools.execute(call(RecordTools.DONE, """{"id":"$id","date":"2026-10-25"}"""))
        assertEquals(listOf("2026-10-25"), db.records().doneDays(id))

        val before = obj(tools.execute(call(RecordTools.DONE, """{"id":"$id","date":"2026-10-19"}""")))
        assertEquals("error", before["status"]!!.jsonPrimitive.content)

        val agenda = arr(tools.execute(call(RecordTools.AGENDA, """{"from":"2026-10-24","to":"2026-10-25"}""")))
        assertEquals(listOf(false, true), agenda.map { it.jsonObject["done"]!!.jsonPrimitive.content.toBoolean() })
    }

    @Test
    fun deletingTakesTheRecordAway() = runTest {
        val (tools, agenda) = setup()
        val id = obj(tools.execute(call(RecordTools.CREATE, """{"type":"note","body":"讀經體會","date":"2026-10-25"}""")))["id"]!!.jsonPrimitive.content
        val p = tools.propose(call(RecordTools.DELETE, """{"id":"$id"}"""))
        assertEquals(Preview.Action.Delete, p.action)
        tools.execute(call(RecordTools.DELETE, """{"id":"$id"}"""))
        assertNull(agenda.get(id))
    }

    @Test
    fun recitationIsReadAndCountedOnlyThroughTheCounter() = runTest {
        val (tools, _) = setup()
        db.recitation().insert(RecitationSession("s1", "2026-10-24", PracticeId.of("南無阿彌陀佛"), 1080, 1, 2))
        db.recitation().insert(RecitationSession("s2", "2026-10-25", PracticeId.of("南無阿彌陀佛"), 540, 3, 4))
        db.recitation().insert(RecitationSession("s3", "2026-10-25", PracticeId.of("南無觀世音菩薩"), 108, 5, 6))
        val stats = obj(tools.execute(call(RecordTools.STATS, """{"from":"2026-10-19","to":"2026-10-25"}""")))
        assertEquals(1728L, stats["total"]!!.jsonPrimitive.long)
        assertEquals(2, stats["days"]!!.jsonArray.size)
        // Each 功課 has its own total, most recited first, under the name it is shown by, never its id.
        val phrases = stats["phrases"]!!.jsonArray.map { it.jsonObject["phrase"]!!.jsonPrimitive.content to it.jsonObject["count"]!!.jsonPrimitive.long }
        assertEquals(listOf("南無阿彌陀佛" to 1620L, "南無觀世音菩薩" to 108L), phrases)
        val oct25 = stats["days"]!!.jsonArray.last().jsonObject
        assertEquals(648, oct25["count"]!!.jsonPrimitive.int)
        assertEquals(108, oct25["phrases"]!!.jsonObject["南無觀世音菩薩"]!!.jsonPrimitive.int)
        assertNull(stats["days"]!!.jsonArray.first().jsonObject["phrases"])
        assertFalse(tools.needsConfirmation(RecordTools.STATS))
        // With no counter to write through there is no counting tool at all: the model is never told of one.
        assertTrue(tools.specs.none { it.name == RecordTools.COUNT })
        // Where there is one, a count is a card first, as every write is.
        assertTrue(tools.needsConfirmation(RecordTools.COUNT))
    }

    @Test
    fun aCountTheUserSaidGoesInThroughTheCounter() = runTest {
        val counter = RecitationCounter(db.recitation(), backgroundScope, time)
        val own = PracticeId.of("大悲咒")
        val settings = CounterSettings(own = listOf(own), names = mapOf(own to "大悲咒"), units = mapOf(own to PracticeUnit.Bian))
        val (tools, _) = setup(counts = counter, settings = settings)
        assertTrue(tools.specs.any { it.name == RecordTools.COUNT })

        // The card says the 功課, the number and the unit it is counted in, and the day it goes on.
        val c = call(RecordTools.COUNT, """{"phrase":"大悲咒","count":7}""")
        val p = tools.propose(c)
        assertEquals(Preview.Action.Count, p.action)
        assertEquals("大悲咒", p.title)
        assertEquals(7, p.count)
        assertEquals("bian", p.unit)
        assertEquals("2026-10-25", p.date)

        // Written only through the counter: it lands under the 功課's id, on today.
        assertEquals("done", obj(tools.execute(c))["status"]!!.jsonPrimitive.content)
        assertEquals(listOf(own to 7), db.recitation().practiceTotals("2026-10-25", "2026-10-25").map { it.practice to it.total })

        // An earlier day is a 補記.
        assertEquals("done", obj(tools.execute(call(RecordTools.COUNT, """{"phrase":"大悲咒","count":3,"date":"2026-10-24"}""")))["status"]!!.jsonPrimitive.content)
        assertEquals(3, db.recitation().practiceTotals("2026-10-24", "2026-10-24").single().total)

        // A day still to come, one too far back, a 功課 the user does not keep and no number are refused.
        for (args in listOf(
            """{"phrase":"大悲咒","count":1,"date":"2026-10-26"}""",
            """{"phrase":"大悲咒","count":1,"date":"2026-10-01"}""",
            """{"phrase":"金剛經","count":1}""",
            """{"phrase":"大悲咒","count":0}""",
        )) {
            assertEquals("error", obj(tools.execute(call(RecordTools.COUNT, args)))["status"]!!.jsonPrimitive.content)
        }
        // Nothing of the refused ones was written.
        assertEquals(10L, db.recitation().practiceTotals("2026-10-01", "2026-10-26").sumOf { it.total.toLong() })
    }

    @Test
    fun aSpanOfDaysComesBackAsItsShapeNotItsRows() = runTest {
        val counter = RecitationCounter(db.recitation(), backgroundScope, time)
        val own = PracticeId.of("大悲咒")
        val settings = CounterSettings(own = listOf(own), names = mapOf(own to "大悲咒"), units = mapOf(own to PracticeUnit.Bian))
        val (tools, agenda) = setup(counts = counter, settings = settings)
        tools.execute(call(RecordTools.CREATE, """{"type":"todo","title":"買香","date":"2026-10-20"}"""))
        tools.execute(call(RecordTools.CREATE, """{"type":"event","title":"共修","date":"2026-10-21","time":"19:00"}"""))
        tools.execute(call(RecordTools.CREATE, """{"type":"diary","body":"今天讀到「敦倫盡分」","date":"2026-10-22"}"""))
        tools.execute(call(RecordTools.COUNT, """{"phrase":"大悲咒","count":7}"""))

        val out = obj(tools.execute(call(RecordTools.PERIOD, """{"from":"2026-10-01","to":"2026-10-25"}""")))
        // How many of each kind, not the rows themselves.
        val records = out["records"]!!.jsonObject
        assertEquals(1, records["todo"]!!.jsonPrimitive.int)
        assertEquals(1, records["event"]!!.jsonPrimitive.int)
        assertEquals(1, records["diary"]!!.jsonPrimitive.int)
        // The 功課 in its own unit, never added to another's.
        val practice = out["practice"]!!.jsonArray.single().jsonObject
        assertEquals("大悲咒", practice["phrase"]!!.jsonPrimitive.content)
        assertEquals(7, practice["count"]!!.jsonPrimitive.int)
        assertEquals("遍", practice["unit"]!!.jsonPrimitive.content)
        // The titles of what was written, and not a word of what is in them.
        val written = out["written"]!!.jsonArray.map { it.jsonObject }
        assertEquals(listOf("diary"), written.map { it["type"]!!.jsonPrimitive.content })
        assertFalse("只給題目，不給內容", out.toString().contains("敦倫盡分，"))
        assertTrue(written.single()["title"]!!.jsonPrimitive.content.isNotEmpty())
        assertEquals("2026-10-22", written.single()["date"]!!.jsonPrimitive.content)
        // 功過格 beans are not records 蓮寶 counts.
        agenda.addDeed(java.time.LocalDate.parse("2026-10-23"), RecordType.Merit, "")
        val again = obj(tools.execute(call(RecordTools.PERIOD, """{"from":"2026-10-01","to":"2026-10-25"}""")))
        assertNull(again["records"]!!.jsonObject["merit"])
    }

    @Test
    fun theCountsCarryTheUsersOwnTargetAndWhereTodayStands() = runTest {
        val counter = RecitationCounter(db.recitation(), backgroundScope, time)
        val own = PracticeId.of("大悲咒")
        val settings = CounterSettings(
            own = listOf(own), names = mapOf(own to "大悲咒"), units = mapOf(own to PracticeUnit.Bian),
            goals = mapOf(own to 21),
        )
        val (tools, _) = setup(counts = counter, settings = settings)
        tools.execute(call(RecordTools.COUNT, """{"phrase":"大悲咒","count":7}"""))

        val p = obj(tools.execute(call(RecordTools.STATS, """{"from":"2026-10-20","to":"2026-10-25"}""")))["phrases"]!!
            .jsonArray.single().jsonObject
        // The target the user set, and what is on today, so 「今天的定課還差多少」 can be answered.
        assertEquals(21, p["goal"]!!.jsonPrimitive.int)
        assertEquals(7, p["today"]!!.jsonPrimitive.int)

        // A 功課 with no target of its own carries none: nothing is suggested to the user.
        val none = PracticeId.of("心經")
        val (bare, _) = setup(counts = counter, settings = settings.copy(own = listOf(none), names = mapOf(none to "心經"), goals = emptyMap()))
        bare.execute(call(RecordTools.COUNT, """{"phrase":"心經","count":1}"""))
        val row = obj(bare.execute(call(RecordTools.STATS, """{"from":"2026-10-25","to":"2026-10-25"}""")))["phrases"]!!
            .jsonArray.first { it.jsonObject["phrase"]!!.jsonPrimitive.content == "心經" }.jsonObject
        assertNull(row["goal"])
    }

    @Test
    fun queriesFilterByTypeTextAndTag() = runTest {
        val (tools, _) = setup()
        tools.execute(call(RecordTools.CREATE, """{"type":"todo","title":"放生","date":"2026-10-26","tags":["護生"]}"""))
        tools.execute(call(RecordTools.CREATE, """{"type":"note","body":"讀到戒殺一段","date":"2026-10-25","tags":["護生"]}"""))
        val byTag = arr(tools.execute(call(RecordTools.QUERY, """{"text":"護生"}""")))
        assertEquals(2, byTag.size)
        val notes = arr(tools.execute(call(RecordTools.QUERY, """{"type":"note"}""")))
        assertEquals("note", (notes.single() as JsonObject)["type"]!!.jsonPrimitive.content)
    }

    @Test
    fun theLunarCalendarFindsEveryFirstAndTheHolyDays() = runTest {
        val (tools, _) = setup()
        // Every 初一 for a year: twelve or thirteen of them, each a lunar first.
        val firsts = arr(tools.execute(call(RecordTools.LUNAR, """{"from":"2026-10-25","to":"2027-10-24","lunar_day":1}""")))
        assertTrue(firsts.size in 12..13)
        assertTrue(firsts.all { it.jsonObject["lunar"]!!.jsonPrimitive.content.endsWith("初一") })
        assertEquals("2026-11-09", firsts.first().jsonObject["date"]!!.jsonPrimitive.content)
        // The holy days ahead, with their names.
        val holy = arr(tools.execute(call(RecordTools.LUNAR, """{"from":"2026-10-25","to":"2026-12-31","holy_only":true}""")))
        val first = holy.first().jsonObject
        assertEquals("2026-10-28", first["date"]!!.jsonPrimitive.content)
        assertEquals("觀世音菩薩出家日", first["holy_day"]!!.jsonPrimitive.content)
        assertTrue(holy.any { it.jsonObject["holy_day"]!!.jsonPrimitive.content == "阿彌陀佛聖誕" })
        // Unfiltered, a long range is refused rather than flooding the model.
        assertEquals("error", obj(tools.execute(call(RecordTools.LUNAR, """{"from":"2026-10-25","to":"2027-10-24"}""")))["status"]!!.jsonPrimitive.content)
    }

    @Test
    fun aFirstAndFifteenthReminderRepeatsByTheLunarMonth() = runTest {
        val (tools, agenda) = setup()
        val c = call(RecordTools.CREATE, """{"type":"todo","title":"吃素","date":"2026-11-09","time":"06:00","repeat":"lunar_monthly","remind_before_minutes":0}""")
        assertEquals(Repeat.LunarMonthly, tools.propose(c).repeat)
        val id = obj(tools.execute(c))["id"]!!.jsonPrimitive.content
        assertEquals(Repeat.LunarMonthly, agenda.get(id)!!.repeat)
        // The agenda tells the model the same name back, on the next 初一.
        val days = arr(tools.execute(call(RecordTools.AGENDA, """{"from":"2026-11-10","to":"2026-12-31"}""")))
        val next = days.first { it.jsonObject["id"]!!.jsonPrimitive.content == id }.jsonObject
        assertEquals("lunar_monthly", next["repeat"]!!.jsonPrimitive.content)
        assertEquals("2026-12-09", next["date"]!!.jsonPrimitive.content)
    }

    @Test
    fun theFirstAndFifteenthAreOneRecordNotTwo() = runTest {
        val (tools, agenda) = setup()
        val c = call(RecordTools.CREATE, """{"type":"todo","title":"吃素","date":"2026-11-09","time":"06:00","repeat":"lunar_twice_monthly","remind_before_minutes":0}""")
        assertEquals(Repeat.LunarTwiceMonthly, tools.propose(c).repeat)
        val id = obj(tools.execute(c))["id"]!!.jsonPrimitive.content
        assertEquals(Repeat.LunarTwiceMonthly, agenda.get(id)!!.repeat)
        // 2026-11-09 is 十一月初一: the next is its 十五, then the month after's 初一, two a month and no more.
        val days = arr(tools.execute(call(RecordTools.AGENDA, """{"from":"2026-11-10","to":"2026-12-31"}""")))
            .filter { it.jsonObject["id"]!!.jsonPrimitive.content == id }
        assertEquals(listOf("2026-11-23", "2026-12-09", "2026-12-23"), days.map { it.jsonObject["date"]!!.jsonPrimitive.content })
        assertEquals("lunar_twice_monthly", days.first().jsonObject["repeat"]!!.jsonPrimitive.content)
    }

    @Test
    fun aRepeatCanEndOnADay() = runTest {
        val (tools, agenda) = setup()
        val c = call(RecordTools.CREATE, """{"type":"todo","title":"吃藥","date":"2026-10-25","time":"21:00","repeat":"daily","repeat_until":"2026-10-31"}""")
        assertEquals("2026-10-31", tools.propose(c).repeatUntil)
        val id = obj(tools.execute(c))["id"]!!.jsonPrimitive.content
        assertEquals("2026-10-31", agenda.get(id)!!.repeatUntil)
        assertEquals(7, agenda.occurrences(java.time.LocalDate.parse("2026-10-20"), java.time.LocalDate.parse("2026-11-10")).first().size)
        // Saying it goes on without end clears it.
        tools.execute(call(RecordTools.UPDATE, """{"id":"$id","repeat_until":""}"""))
        assertNull(agenda.get(id)!!.repeatUntil)
        try {
            tools.propose(call(RecordTools.CREATE, """{"type":"todo","title":"x","date":"2026-10-25","repeat_until":"2026-10-31"}"""))
            fail("an end needs a repeat")
        } catch (e: ToolArgumentException) {
            assertTrue(e.message!!.contains("repeat_until"))
        }
    }

    @Test
    fun aRepeatChangedFromADayKeepsTheDaysBefore() = runTest {
        val (tools, agenda) = setup()
        val id = obj(tools.execute(call(RecordTools.CREATE, """{"type":"event","title":"共修","date":"2026-10-21","time":"15:00","repeat":"weekly","tags":["共修"]}""")))["id"]!!.jsonPrimitive.content
        val c = call(RecordTools.UPDATE, """{"id":"$id","time":"16:00","from":"2026-11-02"}""")
        val p = tools.propose(c)
        assertEquals("2026-11-02", p.from)
        assertEquals("2026-11-04", p.date)
        val fresh = obj(tools.execute(c))["id"]!!.jsonPrimitive.content
        // The old record ends the day before the change was made from, which is what the answer
        // says too; the days between hold no occurrence either way, and an item moved on to a
        // later day must not stay standing on the days it left.
        assertEquals("2026-11-01", agenda.get(id)!!.repeatUntil)
        assertEquals(15 * 60, agenda.get(id)!!.time)
        assertEquals(16 * 60, agenda.get(fresh)!!.time)
        assertEquals(listOf("共修"), agenda.tags(fresh))
        val days = agenda.occurrences(java.time.LocalDate.parse("2026-10-21"), java.time.LocalDate.parse("2026-11-11")).first()
        assertEquals(listOf("2026-10-21" to 900, "2026-10-28" to 900, "2026-11-04" to 960, "2026-11-11" to 960), days.map { it.day.toString() to it.item.time })
    }

    @Test
    fun aRepeatDeletedFromADayKeepsTheDaysBefore() = runTest {
        val (tools, agenda) = setup()
        val id = obj(tools.execute(call(RecordTools.CREATE, """{"type":"todo","title":"念佛","date":"2026-10-20","repeat":"daily"}""")))["id"]!!.jsonPrimitive.content
        val c = call(RecordTools.DELETE, """{"id":"$id","from":"2026-10-26"}""")
        assertEquals("2026-10-26", tools.propose(c).from)
        tools.execute(c)
        assertEquals("2026-10-25", agenda.get(id)!!.repeatUntil)
        // A day at or before the start is every day.
        val whole = call(RecordTools.DELETE, """{"id":"$id","from":"2026-10-20"}""")
        assertNull(tools.propose(whole).from)
        tools.execute(whole)
        assertNull(agenda.get(id))
    }

    @Test
    fun theBooksOnThePhoneAreSearchedWordForWordAndCiteTheirPassage() = runTest {
        val corpus = CorpusStore(context)
        val agenda = Agenda(db, corpus, Reminders(context, db.records(), time), time, backgroundScope)
        val tools = RecordTools(agenda, db, AgentRegistry(), { null }, CitationResolver(corpus), time, searchBooks = { text, limit -> corpus.search(text, limit, titleLimit = 2) })
        val found = obj(tools.execute(call(RecordTools.SEARCH, """{"text":"念佛","limit":3}""")))
        val sources = found["sources"]!!.jsonArray
        assertTrue(sources.size in 1..3)
        val first = sources.first { it.jsonObject["paragraph"] != null }.jsonObject
        assertTrue(first["excerpt"]!!.jsonPrimitive.content.contains("念佛"))
        assertEquals("true", first["verified"]!!.jsonPrimitive.content)
        // Nothing found says so, in words the model can pass on.
        val none = obj(tools.execute(call(RecordTools.SEARCH, """{"text":"這句話不在任何書裡XYZ"}""")))
        assertEquals(0, none["sources"]!!.jsonArray.size)
        assertTrue(none["note"]!!.jsonPrimitive.content.contains("沒有找到"))
    }

    @Test
    fun forgettingRemovesAtOnceAndCanBeTakenBack() = runTest {
        val (tools, _) = setup()
        val about = org.foyue.lotus.data.AboutMe(db.memories(), time)
        about.add("母親有高血壓", Memory.SOURCE_ASSISTANT)
        about.add("早上六點做早課")
        val done = obj(tools.execute(call(RecordTools.FORGET, """{"text":"高血壓"}""")))
        assertEquals("母親有高血壓", done["forgotten"]!!.jsonPrimitive.content)
        assertEquals(listOf("早上六點做早課"), about.allNow().map { it.text })
        about.undo(about.recentByAssistant().first().first { it.removed })
        assertEquals(2, about.allNow().size)
        assertEquals("error", obj(tools.execute(call(RecordTools.FORGET, """{"text":"不存在的事"}""")))["status"]!!.jsonPrimitive.content)
    }

    @Test
    fun aPassageIsReadWholeFromTheBookOnThePhoneAndIsItsOwnSource() = runTest {
        val corpus = CorpusStore(context)
        val agenda = Agenda(db, corpus, Reminders(context, db.records(), time), time, backgroundScope)
        val tools = RecordTools(
            agenda, db, AgentRegistry(), { null }, CitationResolver(corpus), time,
            searchBooks = { text, limit -> corpus.search(text, limit, titleLimit = 2) },
            readArticle = { id -> corpus.article(id) },
        )
        val found = obj(tools.execute(call(RecordTools.SEARCH, """{"text":"念佛","limit":5}""")))
        val hit = found["sources"]!!.jsonArray.map { it.jsonObject }.first { it["paragraph"] != null }
        val id = hit["articleId"]!!.jsonPrimitive.content
        val at = hit["paragraph"]!!.jsonPrimitive.int
        val read = obj(tools.execute(call(RecordTools.READ_PASSAGE, """{"article_id":"$id","paragraph":$at}""")))
        val passages = read["paragraphs"]!!.jsonArray.map { it.jsonObject }
        assertEquals(1, passages.size)
        assertEquals(at, passages.first()["paragraph"]!!.jsonPrimitive.int)
        // The whole paragraph, not the forty characters a search gives: enough to quote word for word.
        val whole = passages.first()["text"]!!.jsonPrimitive.content
        assertTrue(whole.length >= hit["excerpt"]!!.jsonPrimitive.content.trim('…').length)
        assertTrue(whole.contains("念佛"))
        // Each paragraph read is a source of its own, checked, so a quote of it opens where it stands.
        val source = read["sources"]!!.jsonArray.single().jsonObject
        assertEquals(id, source["articleId"]!!.jsonPrimitive.content)
        assertEquals(at, source["paragraph"]!!.jsonPrimitive.int)
        assertEquals("true", source["verified"]!!.jsonPrimitive.content)
        // Several paragraphs at once, and a book that is not on the phone said so in words.
        val several = obj(tools.execute(call(RecordTools.READ_PASSAGE, """{"article_id":"$id","paragraph":0,"count":5}""")))
        assertTrue(several["paragraphs"]!!.jsonArray.size in 1..5)
        val missing = obj(tools.execute(call(RecordTools.READ_PASSAGE, """{"article_id":"not-a-book-on-this-phone"}""")))
        assertEquals("error", missing["status"]!!.jsonPrimitive.content)
    }

    @Test
    fun webResultsAreSourcesWithTheirAddressAndAHeldSearchShowsItsWords() = runTest {
        val corpus = CorpusStore(context)
        val agenda = Agenda(db, corpus, Reminders(context, db.records(), time), time, backgroundScope)
        val web = object : Web {
            override suspend fun search(query: String, freshness: String?) =
                listOf(WebResult("週末法會", "https://www.example.org/a", "週六上午九點", "", "2026-10-30"))

            override suspend fun read(url: String): WebPage = throw org.foyue.lotus.ask.AskFailure(org.foyue.lotus.ask.AskFailure.Kind.Protocol, "只能讀公開的網頁")
        }
        val tools = RecordTools(agenda, db, AgentRegistry(), { null }, CitationResolver(corpus), time, web = web)
        assertTrue(tools.specs.any { it.name == RecordTools.WEB_SEARCH })
        val found = obj(tools.execute(call(RecordTools.WEB_SEARCH, """{"query":"法會","freshness":"oneWeek"}""")))
        val first = found["sources"]!!.jsonArray.single().jsonObject
        assertEquals("https://www.example.org/a", first["url"]!!.jsonPrimitive.content)
        // No site name: the address's host stands for it. Never marked as checked scripture.
        assertEquals("example.org", first["book"]!!.jsonPrimitive.content)
        assertEquals(null, first["verified"])
        assertEquals("error", obj(tools.execute(call(RecordTools.READ_PAGE, """{"url":"http://10.0.0.1/"}""")))["status"]!!.jsonPrimitive.content)

        val card = tools.propose(call(RecordTools.WEB_SEARCH, """{"query":"法會"}"""))
        assertEquals(Preview.Action.Send, card.action)
        assertEquals("法會", card.title)
        // Without the web, 蓮寶 is not offered it.
        assertTrue(setup().first.specs.none { it.name == RecordTools.WEB_SEARCH })
    }
}
