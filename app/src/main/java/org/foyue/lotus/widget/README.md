# widget — 今天 on the home screen

> One module of Lotus V2 (蓮寶). What the app stands for, how it is built and run, and the rules
> no module may break are in `AGENTS.md` at the root of the repository.

`widget/TodayWidget` 今天 on the home screen (11-27): the date and its lunar day (節氣, holy day, 齋日 as the setting has it) over
the day's to-dos and events in the drawer's order, as many 48dp lines as its height holds and the rest one "+N"; a to-do's ring
ticks it there and then (`TodayWidget.Actions`, not exported, `Agenda.setDoneNow`), anything else opens today in the journal's
drawer. It shows no diary, 功過格 or count, adds nothing, follows the database while the app runs (`watch`, Room's invalidation),
and is drawn afresh at every start, at midnight and when the clock or zone moves. Its words take their colours from its layout
(`values-night/widget.xml`), so the home screen turning dark recolours it.
