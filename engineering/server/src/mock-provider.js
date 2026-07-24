const SUPPORTED_LANGUAGES = new Set(['zh', 'en', 'th']);

const CONCEPTS = Object.freeze({
  patient: {
    zh: '右下这颗牙咬硬的东西会疼，但是平时不疼。',
    en: 'This lower-right tooth hurts when I chew hard food, but it does not hurt normally.',
    th: 'ฟันล่างขวาซี่นี้เจ็บเวลาเคี้ยวของแข็ง แต่ปกติไม่เจ็บ',
  },
  doctor: {
    zh: '症状大约从两周前开始，对吗？',
    en: 'Did the symptoms start about two weeks ago?',
    th: 'อาการเริ่มมาประมาณสองสัปดาห์ใช่ไหมครับ',
  },
});

const PATIENT_ENTITIES = Object.freeze({
  zh: [
    { type: 'site', label: '部位：右下' },
    { type: 'negation', label: '否定：平时不疼' },
  ],
  en: [
    { type: 'site', label: 'Site: lower right' },
    { type: 'negation', label: 'Negation: no pain normally' },
  ],
  th: [
    { type: 'site', label: 'ตำแหน่ง: ล่างขวา' },
    { type: 'negation', label: 'ปฏิเสธ: ปกติไม่เจ็บ' },
  ],
});

const DOCTOR_ENTITIES = Object.freeze({
  zh: [{ type: 'time', label: '时间：约两周' }],
  en: [{ type: 'time', label: 'Time: about two weeks' }],
  th: [{ type: 'time', label: 'เวลา: ประมาณสองสัปดาห์' }],
});

export class MockProvider {
  async finalize({ speaker, sourceLanguage, targetLanguage, sequence }) {
    if (!SUPPORTED_LANGUAGES.has(sourceLanguage) || !SUPPORTED_LANGUAGES.has(targetLanguage)) {
      throw new Error(`unsupported language direction: ${sourceLanguage}->${targetLanguage}`);
    }
    if (sourceLanguage === targetLanguage) {
      throw new Error('source and target languages must differ');
    }
    if (speaker !== 'patient' && speaker !== 'doctor') {
      throw new Error(`unsupported speaker: ${speaker}`);
    }
    const entities = speaker === 'patient'
      ? PATIENT_ENTITIES[sourceLanguage]
      : DOCTOR_ENTITIES[sourceLanguage];
    return {
      sequence,
      speaker,
      sourceLanguage,
      targetLanguage,
      transcript: CONCEPTS[speaker][sourceLanguage],
      translation: CONCEPTS[speaker][targetLanguage],
      entities: entities.map((entity) => ({ ...entity })),
      simulated: true,
    };
  }
}
