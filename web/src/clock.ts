// The hybrid logical clock every device stamps its changes with (sync/README.md, Clocks; the app's sync/Hlc.kt):
// 13 digits of milliseconds, 6 of a counter and the device's 16 hex, so two compare as text as the vault compares
// them, and each stamp is later than everything this browser has written or seen.

const FORM = /^(\d{13})-(\d{6})-([0-9a-f]{16})$/;
const MAX_COUNTER = 999_999;

export function msOf(hlc: string): number {
  const m = FORM.exec(hlc);
  return m ? Number(m[1]) : 0;
}

export function format(ms: number, counter: number, device: string): string {
  return `${String(ms).padStart(13, "0")}-${String(counter).padStart(6, "0")}-${device}`;
}

export class Clock {
  readonly device: string;
  last: string | null;

  constructor(device: string, last: string | null = null) {
    this.device = device;
    this.last = last;
    if (!/^[0-9a-f]{16}$/.test(device)) throw new Error("device");
  }

  /** A stamp later than every one before it, at [at] when that is ahead of them. */
  next(at: number): string {
    const m = this.last ? FORM.exec(this.last) : null;
    let made: string;
    if (!m || at > Number(m[1])) made = format(at, 0, this.device);
    else if (Number(m[2]) < MAX_COUNTER) made = format(Number(m[1]), Number(m[2]) + 1, this.device);
    else made = format(Number(m[1]) + 1, 0, this.device);
    this.last = made;
    return made;
  }

  /** Takes in another device's stamp, so the next one written here is later. */
  seen(other: string): void {
    const o = FORM.exec(other);
    if (!o) return;
    const l = this.last ? FORM.exec(this.last) : null;
    const later = !l || Number(o[1]) > Number(l[1]) || (Number(o[1]) === Number(l[1]) && Number(o[2]) > Number(l[2]));
    if (later) this.last = format(Number(o[1]), Number(o[2]), this.device);
  }
}

/** A device id no phone is given: 16 random hex. */
export function newDevice(): string {
  return Array.from(crypto.getRandomValues(new Uint8Array(8)), (b) => b.toString(16).padStart(2, "0")).join("");
}
