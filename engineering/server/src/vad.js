export function pcmRms(pcm) {
  if (pcm.length % 2 !== 0) {
    throw new Error('PCM must contain whole 16-bit samples');
  }
  if (pcm.length === 0) return 0;
  let sumSquares = 0;
  const sampleCount = pcm.length / 2;
  for (let offset = 0; offset < pcm.length; offset += 2) {
    const sample = pcm.readInt16LE(offset);
    sumSquares += sample * sample;
  }
  return Math.round(Math.sqrt(sumSquares / sampleCount));
}

export class EnergyVad {
  #startFrames;
  #endFrames;
  #threshold;
  #loudFrames = 0;
  #silentFrames = 0;
  #sequence = 0;

  constructor({ startFrames = 3, endFrames = 40, threshold = 700 } = {}) {
    if (startFrames < 1 || endFrames < 1 || threshold < 0) {
      throw new Error('invalid VAD configuration');
    }
    this.#startFrames = startFrames;
    this.#endFrames = endFrames;
    this.#threshold = threshold;
    this.isSpeaking = false;
  }

  push(pcm) {
    const rms = pcmRms(pcm);
    const loud = rms >= this.#threshold;

    if (!this.isSpeaking) {
      this.#loudFrames = loud ? this.#loudFrames + 1 : 0;
      if (this.#loudFrames >= this.#startFrames) {
        this.isSpeaking = true;
        this.#loudFrames = 0;
        this.#silentFrames = 0;
        this.#sequence += 1;
        return { type: 'speech.start', sequence: this.#sequence, rms };
      }
      return { type: 'audio.level', rms };
    }

    this.#silentFrames = loud ? 0 : this.#silentFrames + 1;
    if (this.#silentFrames >= this.#endFrames) {
      this.isSpeaking = false;
      this.#silentFrames = 0;
      return { type: 'utterance.end', sequence: this.#sequence, rms };
    }
    return { type: 'speech.active', sequence: this.#sequence, rms };
  }

  reset() {
    if (this.isSpeaking && this.#sequence > 0) this.#sequence -= 1;
    this.isSpeaking = false;
    this.#loudFrames = 0;
    this.#silentFrames = 0;
  }
}
