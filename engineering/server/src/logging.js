export function eventLogLine(direction, value) {
  if (value.event === 'audio.level') return null;
  const details = [];
  if (Number.isInteger(value.sequence)) details.push(`sequence=${value.sequence}`);
  if (Number.isFinite(value.rms)) details.push(`rms=${value.rms}`);
  return `${direction} event=${value.event}${details.length ? ` ${details.join(' ')}` : ''}`;
}
