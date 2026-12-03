export type HistoryDateAdapter = {
  zone: string;
  toLocal: (instant: string) => string;
  candidates: (local: string) => string[];
};
// Intl supplies the selected zone's actual offsets. Enumerating offsets around the
// requested day handles gaps/overlaps without Date's silent DST normalisation.
export function createHistoryDateAdapter(
  zone = Intl.DateTimeFormat().resolvedOptions().timeZone,
): HistoryDateAdapter {
  const format = new Intl.DateTimeFormat("en-CA", {
    timeZone: zone,
    year: "numeric",
    month: "2-digit",
    day: "2-digit",
    hour: "2-digit",
    minute: "2-digit",
    second: "2-digit",
    hourCycle: "h23",
  });
  function localParts(date: Date) {
    const p = Object.fromEntries(format.formatToParts(date).map((part) => [part.type, part.value]));
    return `${p.year}-${p.month}-${p.day}T${p.hour}:${p.minute}:${p.second}`;
  }
  function toLocal(instant: string) {
    const date = new Date(instant);
    return `${localParts(date)}.${String(date.getUTCMilliseconds()).padStart(3, "0")}`;
  }
  function candidates(local: string) {
    if (!/^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}(:\d{2}(\.\d{1,3})?)?$/.test(local)) return [];
    const wall = new Date(local + "Z");
    if (!Number.isFinite(wall.getTime())) return [];
    const normalized = wall.toISOString().slice(0, -1);
    if (!normalized.startsWith(local)) return [];
    const offsets = new Set<number>();
    for (let hour = -48; hour <= 48; hour += 6) {
      const sample = new Date(wall.getTime() + hour * 3600000);
      offsets.add(
        new Date(localParts(sample) + "Z").getTime() - Math.floor(sample.getTime() / 1000) * 1000,
      );
    }
    return [...offsets]
      .map((offset) => new Date(wall.getTime() - offset).toISOString())
      .filter((instant) => toLocal(instant) === normalized)
      .sort();
  }
  return { zone, toLocal, candidates };
}
