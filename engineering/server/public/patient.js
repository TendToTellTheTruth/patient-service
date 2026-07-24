const translations = {
  zh: {
    title: '牙科就诊助手', subtitle: '诊前信息与诊后小结', language: '语言', intakeTitle: '诊前轻问诊', intakeHelp: '请填写您本人了解的信息；AI 不判断适合什么治疗。', goal: '本次目标与最关注的问题 *', concerns: '疼痛、开始时间、诱因及其他症状 *', previousDental: '既往牙科操作', medicalHistory: '疾病史', allergies: '过敏史', medications: '当前用药', pregnancy: '妊娠相关', anesthesiaIssues: '既往麻醉问题', bleedingRisk: '出血或抗凝相关', wantsTitle: '希望牙医重点解释', wantsCosts: '费用构成', wantsRecovery: '恢复时间和准备事项', wantsAlternatives: '可选择的治疗路径', consentTitle: 'AI 辅助与采音授权', aiConsent: '我同意本次就诊使用 AI 辅助整理和翻译；我可以随时退出。', audioConsent: '我同意本次沟通采音；工程验证不保存原始录音。', submit: '提交诊前信息', waitingTitle: '诊前信息已提交', waitingText: '牙医将结合当面沟通进行确认。诊后小结发布后会显示在本页面。', approved: '牙医已确认', summaryTitle: '本次就诊小结', teachBackTitle: '理解确认', teachBackSubmit: '提交理解确认', submitted: '提交成功', loadError: '无法读取就诊，请联系门诊。'
  },
  en: {
    title: 'Dental Visit Assistant', subtitle: 'Pre-visit information and approved summary', language: 'Language', intakeTitle: 'Pre-visit questionnaire', intakeHelp: 'Enter information you know. AI does not decide which treatment is suitable.', goal: 'Main goal and concern *', concerns: 'Pain, timing, triggers and other symptoms *', previousDental: 'Previous dental procedures', medicalHistory: 'Medical history', allergies: 'Allergies', medications: 'Current medications', pregnancy: 'Pregnancy-related information', anesthesiaIssues: 'Previous anesthesia issues', bleedingRisk: 'Bleeding or anticoagulant concerns', wantsTitle: 'What should the dentist explain?', wantsCosts: 'Cost breakdown', wantsRecovery: 'Recovery and preparation', wantsAlternatives: 'Available treatment paths', consentTitle: 'AI and audio consent', aiConsent: 'I consent to AI-assisted organization and translation for this visit. I may stop at any time.', audioConsent: 'I consent to audio capture for this visit. Raw audio is not retained in this validation.', submit: 'Submit pre-visit information', waitingTitle: 'Pre-visit information submitted', waitingText: 'The dentist will confirm it in person. The approved summary will appear on this page.', approved: 'Dentist approved', summaryTitle: 'Visit summary', teachBackTitle: 'Understanding check', teachBackSubmit: 'Submit answers', submitted: 'Submitted', loadError: 'Visit unavailable. Please contact the clinic.'
  },
  th: {
    title: 'ผู้ช่วยการเข้ารับบริการทันตกรรม', subtitle: 'ข้อมูลก่อนพบแพทย์และสรุปหลังพบแพทย์', language: 'ภาษา', intakeTitle: 'แบบสอบถามก่อนพบทันตแพทย์', intakeHelp: 'กรอกข้อมูลที่ทราบ AI จะไม่ตัดสินว่าการรักษาใดเหมาะสม', goal: 'เป้าหมายและเรื่องที่กังวลมากที่สุด *', concerns: 'อาการปวด ระยะเวลา สิ่งกระตุ้น และอาการอื่น *', previousDental: 'การรักษาทางทันตกรรมที่ผ่านมา', medicalHistory: 'ประวัติโรค', allergies: 'ประวัติแพ้ยา', medications: 'ยาที่ใช้อยู่', pregnancy: 'ข้อมูลเกี่ยวกับการตั้งครรภ์', anesthesiaIssues: 'ปัญหาจากยาชาในอดีต', bleedingRisk: 'ความเสี่ยงเลือดออกหรือยาต้านการแข็งตัว', wantsTitle: 'เรื่องที่ต้องการให้ทันตแพทย์อธิบาย', wantsCosts: 'รายละเอียดค่าใช้จ่าย', wantsRecovery: 'การฟื้นตัวและการเตรียมตัว', wantsAlternatives: 'ทางเลือกการรักษา', consentTitle: 'ความยินยอมใช้ AI และการบันทึกเสียง', aiConsent: 'ยินยอมให้ใช้ AI ช่วยจัดข้อมูลและแปลภาษา และสามารถยุติได้ทุกเมื่อ', audioConsent: 'ยินยอมให้รับเสียงสำหรับการสื่อสารครั้งนี้ โดยไม่เก็บเสียงต้นฉบับ', submit: 'ส่งข้อมูลก่อนพบแพทย์', waitingTitle: 'ส่งข้อมูลแล้ว', waitingText: 'ทันตแพทย์จะยืนยันข้อมูลระหว่างการพบแพทย์ และสรุปที่อนุมัติแล้วจะแสดงในหน้านี้', approved: 'ทันตแพทย์ยืนยันแล้ว', summaryTitle: 'สรุปการเข้ารับบริการ', teachBackTitle: 'ตรวจสอบความเข้าใจ', teachBackSubmit: 'ส่งคำตอบ', submitted: 'ส่งเรียบร้อย', loadError: 'ไม่สามารถเปิดข้อมูลการเข้ารับบริการ กรุณาติดต่อคลินิก'
  }
};

const params = new URLSearchParams(location.search);
const token = params.get('token');
const languageSelect = document.querySelector('#language');
const status = document.querySelector('#page-status');
const intakeView = document.querySelector('#intake-view');
const waitingView = document.querySelector('#waiting-view');
const summaryView = document.querySelector('#summary-view');
const intakeForm = document.querySelector('#intake-form');
const teachBackForm = document.querySelector('#teach-back-form');
let visit;

function t(key) { return translations[languageSelect.value]?.[key] ?? translations.zh[key] ?? key; }
function applyLanguage() {
  document.documentElement.lang = languageSelect.value;
  document.querySelectorAll('[data-i18n]').forEach((node) => { node.textContent = t(node.dataset.i18n); });
}
languageSelect.addEventListener('change', applyLanguage);

function setStatus(message, type = '') {
  status.textContent = message;
  status.className = `notice ${type}`.trim();
}

async function api(path, options) {
  const response = await fetch(path, options);
  const body = await response.json();
  if (!response.ok) throw new Error(body.error || `HTTP ${response.status}`);
  return body;
}

function fieldRow(label, value) {
  const row = document.createElement('div'); row.className = 'summary-row';
  const name = document.createElement('div'); name.className = 'summary-label'; name.textContent = label;
  const content = document.createElement('div'); content.className = 'summary-value'; content.textContent = value || '—';
  row.append(name, content); return row;
}

function renderSummary() {
  const summary = visit.summary;
  document.querySelector('#summary-version').textContent = `v${visit.summaryVersion}`;
  const content = document.querySelector('#summary-content'); content.replaceChildren();
  [['今天讨论', summary.discussion], ['牙医确认的下一步', summary.plan], ['费用', summary.fees], ['注意事项', summary.instructions], ['需要联系门诊的情况', summary.warningSigns], ['复诊', summary.followUp]].forEach(([label, value]) => content.append(fieldRow(label, value)));
  const questions = document.querySelector('#teach-back-questions'); questions.replaceChildren();
  summary.teachBackQuestions.forEach((question, index) => {
    const field = document.createElement('div'); field.className = 'field summary-row';
    const label = document.createElement('label'); label.textContent = question;
    const input = document.createElement('textarea'); input.name = `answer-${index}`; input.required = true;
    field.append(label, input); questions.append(field);
  });
}

function render() {
  intakeView.classList.add('hidden'); waitingView.classList.add('hidden'); summaryView.classList.add('hidden');
  if (!visit.intake) intakeView.classList.remove('hidden');
  else if (!visit.summary || visit.summaryVersion === 0) waitingView.classList.remove('hidden');
  else { summaryView.classList.remove('hidden'); renderSummary(); }
  setStatus(`${visit.patientName} · ${visit.dentistName}`, 'success');
}

intakeForm.addEventListener('submit', async (event) => {
  event.preventDefault();
  const data = Object.fromEntries(new FormData(intakeForm));
  for (const name of ['wantsCosts', 'wantsRecovery', 'wantsAlternatives', 'aiConsent', 'audioConsent']) data[name] = Boolean(new FormData(intakeForm).get(name));
  try {
    const body = await api(`/api/public/visits/${encodeURIComponent(token)}/intake`, { method: 'PUT', headers: { 'content-type': 'application/json' }, body: JSON.stringify(data) });
    visit = body.visit; document.querySelector('#intake-status').textContent = t('submitted'); render();
  } catch (error) { document.querySelector('#intake-status').textContent = error.message; }
});

teachBackForm.addEventListener('submit', async (event) => {
  event.preventDefault();
  const form = new FormData(teachBackForm);
  const answers = visit.summary.teachBackQuestions.map((_, index) => ({ questionIndex: index, answer: form.get(`answer-${index}`) }));
  try {
    await api(`/api/public/visits/${encodeURIComponent(token)}/teach-back`, { method: 'POST', headers: { 'content-type': 'application/json' }, body: JSON.stringify({ answers }) });
    document.querySelector('#teach-back-status').textContent = t('submitted');
  } catch (error) { document.querySelector('#teach-back-status').textContent = error.message; }
});

async function load() {
  applyLanguage();
  if (!token) { setStatus(t('loadError'), 'error'); return; }
  try { visit = (await api(`/api/public/visits/${encodeURIComponent(token)}`)).visit; languageSelect.value = visit.patientLanguage; applyLanguage(); render(); }
  catch { setStatus(t('loadError'), 'error'); }
}
load();
