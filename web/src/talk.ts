// 蓮寶's conversation as the vault's rows tell it (the app's data/Chat.kt and AssistantEngine's reading of it): the
// account's one main thread (`assistant.main_thread`, shared by every device), its messages in the order they were
// made, the cards a message carries (`toolCalls`, a JSON list of StoredCall) and the outcomes that answer them (a
// message whose `toolCallId` names the call). Nothing here writes.

import type { Opened } from "./vault.ts";

export const LOTUS = "baolian";
export const MAIN_THREAD = "assistant.main_thread";

export type Status = "Streaming" | "Done" | "Stopped" | "Failed";

export type ToolCall = { id: string; name: string; arguments: string };

/** What a card shows, as the app's `Preview` (its JSON as kotlinx writes it: defaults left out). */
export type Preview = {
  action: "Create" | "Update" | "Delete" | "MarkDone" | "MarkUndone" | "Send";
  type?: string | null;
  title?: string;
  body?: string;
  date?: string | null;
  time?: number | null;
  repeat?: string;
  repeatUntil?: string | null;
  remindBefore?: number | null;
  tags?: string[];
  aiReadable?: boolean;
  before?: Preview | null;
  id?: string | null;
  similar?: string[];
  category?: string | null;
  from?: string | null;
  endTime?: number | null;
  endDate?: string | null;
  only?: string | null;
  undated?: boolean;
};

export type StoredCall = { call: ToolCall; preview?: Preview | null; onPhone?: boolean };

export type Message = {
  id: string;
  threadId: string;
  fromUser: boolean;
  text: string;
  quote: string | null;
  status: Status;
  error: string | null;
  createdAt: number;
  calls: StoredCall[];
  /** Kept as it was, so a message saved again changes only what it means to. */
  toolCalls: string | null;
  toolCallId: string | null;
};

export type Thread = { id: string; agent: string; title: string; createdAt: number; updatedAt: number; memoryUntil: number };

export type Memory = { id: string; text: string; source: string; createdAt: number; updatedAt: number; kind: string | null; threadId: string | null };

const STATUSES: Status[] = ["Streaming", "Done", "Stopped", "Failed"];

export function callsOf(json: string | null): StoredCall[] {
  if (!json) return [];
  try {
    const list = JSON.parse(json);
    return Array.isArray(list) ? list.filter((s) => s && typeof s.call?.id === "string" && typeof s.call?.name === "string") : [];
  } catch {
    return [];
  }
}

function messageOf(r: any): Message | null {
  if (typeof r?.id !== "string" || typeof r.threadId !== "string") return null;
  const toolCalls = typeof r.toolCalls === "string" ? r.toolCalls : null;
  return {
    id: r.id,
    threadId: r.threadId,
    fromUser: r.fromUser === 1 || r.fromUser === true,
    text: typeof r.text === "string" ? r.text : "",
    quote: r.quote ?? null,
    status: STATUSES.includes(r.status) ? r.status : "Done",
    error: r.error ?? null,
    createdAt: Number(r.createdAt ?? 0),
    calls: callsOf(toolCalls),
    toolCalls,
    toolCallId: r.toolCallId ?? null,
  };
}

/** The conversations, 關於我 and the main thread's id, out of every row the vault holds. */
export class Talk {
  readonly threads = new Map<string, Thread>();
  readonly memories: Memory[] = [];
  private readonly byThread = new Map<string, Message[]>();
  readonly mainThread: string;

  constructor(rows: Opened[]) {
    let main = "";
    for (const o of rows) {
      const r = o.row as any;
      if (!r) continue;
      if (o.table === "chat_message") {
        const m = messageOf(r);
        if (!m) continue;
        const list = this.byThread.get(m.threadId) ?? [];
        list.push(m);
        this.byThread.set(m.threadId, list);
      } else if (o.table === "chat_thread" && typeof r.id === "string") {
        this.threads.set(r.id, { id: r.id, agent: String(r.agent ?? ""), title: String(r.title ?? ""), createdAt: Number(r.createdAt ?? 0),
          updatedAt: Number(r.updatedAt ?? 0), memoryUntil: Number(r.memoryUntil ?? 0) });
      } else if (o.table === "memory" && typeof r.id === "string" && typeof r.text === "string") {
        this.memories.push({ id: r.id, text: r.text, source: String(r.source ?? "user"), createdAt: Number(r.createdAt ?? 0),
          updatedAt: Number(r.updatedAt ?? 0), kind: r.kind ?? null, threadId: r.threadId ?? null });
      } else if (o.table === "setting" && o.key === MAIN_THREAD && typeof r.v?.s === "string") {
        main = r.v.s;
      }
    }
    // Saved in the order things happened: strictly increasing times, the id only to keep two equal ones still.
    for (const list of this.byThread.values()) list.sort((a, b) => a.createdAt - b.createdAt || (a.id < b.id ? -1 : 1));
    this.memories.sort((a, b) => a.createdAt - b.createdAt);
    this.mainThread = main;
  }

  messages(threadId: string): Message[] {
    return this.byThread.get(threadId) ?? [];
  }

  /** The newest time any message of [threadId] was made at, for the next to come after it. */
  lastAt(threadId: string): number {
    const list = this.messages(threadId);
    return list.length ? list[list.length - 1].createdAt : 0;
  }
}

/**
 * What a message’s `error` holds on an answer that came whole but was cut short: the model wrote to
 * the length ceiling and stopped mid-sentence. The answer is still `Done` — nothing more comes by
 * itself — so the chat says it is unfinished and offers to write on. Kept in `error` rather than a
 * column of its own, as the app keeps it (data/Chat.kt), so no device’s schema changes.
 */
export const MESSAGE_CUT = "Cut";

/** Whole as far as it goes, but stopped at the model’s length ceiling: there is more to write. */
export function isCut(m: Message): boolean {
  return !m.fromUser && !m.toolCallId && m.status === "Done" && m.error === MESSAGE_CUT;
}

/** The ids of every call an outcome has answered. */
export function answered(history: Message[]): Set<string> {
  return new Set(history.flatMap((m) => (m.toolCallId ? [m.toolCallId] : [])));
}

/** Cards still waiting, and any reading call cut off before it finished, as AssistantEngine's `openCalls`. */
export function openCalls(history: Message[]): StoredCall[] {
  const done = answered(history);
  return history.flatMap((m) => m.calls).filter((s) => !done.has(s.call.id));
}

/** The outcome message that answers [callId], or undefined. */
export function outcomeOf(history: Message[], callId: string): Message | undefined {
  return history.find((m) => m.toolCallId === callId);
}

export function statusOf(outcome: string): string | null {
  try {
    const o = JSON.parse(outcome);
    return o && typeof o === "object" && typeof o.status === "string" ? o.status : null;
  } catch {
    return null;
  }
}
