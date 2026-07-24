import { execFile } from 'node:child_process';
import { mkdtemp, readFile, rm } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import path from 'node:path';
import { promisify } from 'node:util';

const execFileAsync = promisify(execFile);

const VOICES = Object.freeze({
  zh: 'Tingting',
  en: 'Samantha',
  th: 'Kanya',
});

export function voiceForLanguage(language) {
  const voice = VOICES[language];
  if (!voice) throw new Error(`unsupported TTS language: ${language}`);
  return voice;
}

export function extractPcmFromWav(wav) {
  if (wav.length < 12 || wav.toString('ascii', 0, 4) !== 'RIFF' || wav.toString('ascii', 8, 12) !== 'WAVE') {
    throw new Error('invalid WAV container');
  }
  let offset = 12;
  let format;
  let data;
  while (offset + 8 <= wav.length) {
    const id = wav.toString('ascii', offset, offset + 4);
    const size = wav.readUInt32LE(offset + 4);
    const start = offset + 8;
    const end = start + size;
    if (end > wav.length) throw new Error('truncated WAV chunk');
    if (id === 'fmt ') {
      if (size < 16) throw new Error('invalid WAV format chunk');
      format = {
        audioFormat: wav.readUInt16LE(start),
        channels: wav.readUInt16LE(start + 2),
        sampleRate: wav.readUInt32LE(start + 4),
        bitsPerSample: wav.readUInt16LE(start + 14),
      };
    } else if (id === 'data') {
      data = Buffer.from(wav.subarray(start, end));
    }
    offset = end + (size % 2);
  }
  if (!format || !data) throw new Error('WAV is missing format or data');
  if (format.audioFormat !== 1 || format.bitsPerSample !== 16) {
    throw new Error('TTS output must be 16-bit PCM WAV');
  }
  return {
    sampleRate: format.sampleRate,
    channels: format.channels,
    bitsPerSample: format.bitsPerSample,
    pcm: data,
  };
}

async function systemRunner({ voice, text, sampleRate }) {
  const directory = await mkdtemp(path.join(tmpdir(), 'dental-agent-tts-'));
  const aiff = path.join(directory, 'speech.aiff');
  const wav = path.join(directory, 'speech.wav');
  try {
    await execFileAsync('/usr/bin/say', ['-v', voice, '-o', aiff, text]);
    await execFileAsync('/usr/bin/afconvert', [
      '-f', 'WAVE',
      '-d', `LEI16@${sampleRate}`,
      '-c', '1',
      aiff,
      wav,
    ]);
    return await readFile(wav);
  } finally {
    await rm(directory, { recursive: true, force: true });
  }
}

export async function synthesizeTts({ text, language, runner = systemRunner }) {
  if (!text || !text.trim()) throw new Error('TTS text is required');
  const request = {
    voice: voiceForLanguage(language),
    text,
    sampleRate: 16000,
  };
  const wav = await runner(request);
  return extractPcmFromWav(wav);
}
