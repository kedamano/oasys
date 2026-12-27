export type FieldErrors = Record<string, string>;

export function isEmail(value: string): boolean {
  return /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(value.trim());
}

export function isPhone(value: string): boolean {
  return /^1[3-9]\d{9}$/.test(value.trim());
}

export function isHttpUrl(value: string): boolean {
  return /^https?:\/\/[^\s]+$/i.test(value.trim());
}

export function hasErrors(errors: FieldErrors): boolean {
  return Object.values(errors).some((message) => !!message);
}

export function toDateTimeLocal(value: string): string {
  if (!value) return '';
  return value.replace(' ', 'T').slice(0, 16);
}

export function fromDateTimeLocal(value: string): string {
  if (!value) return '';
  return value.replace('T', ' ').slice(0, 16);
}

export function isAfter(end: string, start: string): boolean {
  if (!start || !end) return true;
  const startTime = new Date(start.replace(' ', 'T')).getTime();
  const endTime = new Date(end.replace(' ', 'T')).getTime();
  if (Number.isNaN(startTime) || Number.isNaN(endTime)) return true;
  return endTime > startTime;
}

export function addHours(value: string, hours: number): string {
  if (!value) return '';
  const date = new Date(value.replace(' ', 'T'));
  if (Number.isNaN(date.getTime())) return '';
  date.setHours(date.getHours() + hours);
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}T${pad(date.getHours())}:${pad(date.getMinutes())}`;
}

export function todayDateString(): string {
  const now = new Date();
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${now.getFullYear()}-${pad(now.getMonth() + 1)}-${pad(now.getDate())}`;
}
