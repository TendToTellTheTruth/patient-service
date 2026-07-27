const params = new URLSearchParams(location.search);
const visitId = params.get('visitId');
const doctorToken = params.get('doctorToken');
const status = document.querySelector('#doctor-status');
const visitStatus = document.querySelector('#visit-status');
const doctorForm = document.querySelector('#doctor-draft');
const patientForm = document.querySelector('#patient-draft');
const summaryFields = ['discussion', 'plan', 'fees', 'instructions', 'warningSigns', 'followUp', 'teachBackQuestions'];
const stageLabels = { created: '建档', previsit: '诊前准备', consultation: '诊中沟通', doctor_confirmation: '医生确认', patient_view: '患者查看' };
const actionLabels = { complete_previsit: '等待患者填写', confirm_identity: '核对身份', use_manual_service: '转人工流程', end_consultation: '结束沟通', review_drafts: '审核草稿', publish_summary: '发布小结', complete_teach_back: '等待患者确认', none: '已完成' };
let visit;

async function request(path, options = {}) {
  const headers = new Headers(options.headers ?? {});
  headers.set('Authorization', `Bearer ${doctorToken ?? ''}`);
  const response = await fetch(path, { ...options, headers });
  const body = await response.json();
  if (!response.ok) throw new Error(body.error || `HTTP ${response.status}`); return body;
}
function setStatus(message, type = '') { status.textContent = message; status.className = `notice ${type}`.trim(); }
function fill(form, values) {
  if (!values) return;
  Object.entries(values).forEach(([key, value]) => {
    const field = form.elements.namedItem(key); if (field) field.value = Array.isArray(value) ? value.join('\n') : value;
  });
}
function summaryRow(label, value) {
  const row = document.createElement('div'); row.className = 'summary-row';
  const name = document.createElement('div'); name.className = 'summary-label'; name.textContent = label;
  const content = document.createElement('div'); content.className = 'summary-value'; content.textContent = value || '-';
  row.append(name, content); return row;
}
function capitalized(value) { return value.charAt(0).toUpperCase() + value.slice(1); }
function fillSummary(scope, values) {
  if (!values) return;
  summaryFields.forEach((key) => {
    const field = patientForm.elements.namedItem(`${scope}${capitalized(key)}`);
    const value = values[key]; if (field) field.value = Array.isArray(value) ? value.join('\n') : value ?? '';
  });
}
function readSummary(scope) {
  return Object.fromEntries(summaryFields.map((key) => {
    const value = patientForm.elements.namedItem(`${scope}${capitalized(key)}`).value.trim();
    return [key, key === 'teachBackQuestions' ? value.split('\n').map((line) => line.trim()).filter(Boolean) : value];
  }));
}

function render() {
  visitStatus.textContent = stageLabels[visit.stage] ?? visit.stage;
  const intake = document.querySelector('#intake-summary'); intake.replaceChildren();
  const values = visit.intake || {};
  [['本次目标', values.goal], ['症状与关注', values.concerns], ['既往牙科操作', values.previousDental], ['疾病史', values.medicalHistory], ['过敏', values.allergies], ['用药', values.medications], ['麻醉问题', values.anesthesiaIssues], ['出血风险', values.bleedingRisk]].forEach(([label, value]) => intake.append(summaryRow(label, value)));
  document.querySelector('#conversation-evidence').textContent = visit.conversation.length
    ? visit.conversation.map((line) => `${line.speaker === 'doctor' ? '牙医' : '患者'} · ${line.sessionId ?? 'legacy'} #${line.sequence} · ${line.sourceLanguage}\n${line.transcript}\n译文：${line.translation}`).join('\n\n')
    : '尚无最终对话';
  fill(doctorForm, visit.doctorDraft);
  const draft = visit.patientDraft;
  fillSummary('source', draft?.sourceContent ?? draft);
  fillSummary('patient', draft?.patientContent);
  const entities = document.querySelector('#critical-entities'); entities.replaceChildren();
  (visit.criticalEntities || []).forEach((label, index) => {
    const wrapper = document.createElement('label'); wrapper.className = 'check';
    const input = document.createElement('input'); input.type = 'checkbox'; input.value = label;
    input.id = `entity-${index}`; input.checked = Boolean(visit.criticalEntitiesConfirmed);
    const span = document.createElement('span'); span.textContent = label; wrapper.append(input, span); entities.append(wrapper);
  });
  document.querySelector('#confirm-record').disabled = !visit.doctorDraft || !visit.consultationEndedAt;
  document.querySelector('#publish-summary').disabled = !visit.doctorDraftConfirmedAt || !visit.criticalEntitiesConfirmed;
  setStatus(`${visit.patientName} · ${visit.dentistName} · 下一步：${actionLabels[visit.nextAction] ?? visit.nextAction}`, 'success');
}

async function load() {
  if (!visitId || !doctorToken) { setStatus('缺少医生访问凭证', 'error'); return; }
  try { visit = (await request(`/api/doctor/visits/${encodeURIComponent(visitId)}`)).visit; render(); }
  catch (error) { setStatus(error.message, 'error'); }
}
async function saveDoctorForm() {
  const body = Object.fromEntries(new FormData(doctorForm));
  await request(`/api/doctor/visits/${encodeURIComponent(visitId)}/doctor-draft`, { method: 'PUT', headers: { 'content-type': 'application/json' }, body: JSON.stringify(body) });
}
async function savePatientForm() {
  const body = { sourceContent: readSummary('source'), patientContent: readSummary('patient') };
  const result = await request(`/api/doctor/visits/${encodeURIComponent(visitId)}/patient-draft`, { method: 'PUT', headers: { 'content-type': 'application/json' }, body: JSON.stringify(body) });
  return result.patientDraftRevision;
}

doctorForm.addEventListener('submit', async (event) => {
  event.preventDefault(); try { await saveDoctorForm(); await load(); setStatus('医生记录草稿已保存，需单独确认', 'success'); } catch (error) { setStatus(error.message, 'error'); }
});
patientForm.addEventListener('submit', async (event) => {
  event.preventDefault(); try { await savePatientForm(); await load(); setStatus('双语患者小结草稿已保存，尚未发布', 'success'); } catch (error) { setStatus(error.message, 'error'); }
});
document.querySelector('#generate-drafts').addEventListener('click', async () => {
  try { await request(`/api/doctor/visits/${encodeURIComponent(visitId)}/drafts`, { method: 'POST', headers: { 'content-type': 'application/json' }, body: '{}' }); await load(); setStatus('草稿已生成，必须由牙医审核', 'success'); } catch (error) { setStatus(error.message, 'error'); }
});
document.querySelector('#confirm-entities').addEventListener('click', async () => {
  const labels = [...document.querySelectorAll('#critical-entities input:checked')].map((input) => input.value);
  try { await request(`/api/doctor/visits/${encodeURIComponent(visitId)}/confirm-entities`, { method: 'POST', headers: { 'content-type': 'application/json' }, body: JSON.stringify({ labels }) }); await load(); setStatus('关键实体已由牙医确认', 'success'); } catch (error) { setStatus(error.message, 'error'); }
});
document.querySelector('#confirm-record').addEventListener('click', async () => {
  try { await saveDoctorForm(); await request(`/api/doctor/visits/${encodeURIComponent(visitId)}/confirm-record`, { method: 'POST', headers: { 'content-type': 'application/json' }, body: '{}' }); await load(); setStatus('医生记录已确认', 'success'); } catch (error) { setStatus(error.message, 'error'); }
});
document.querySelector('#publish-summary').addEventListener('click', async () => {
  const previewConfirmed = Boolean(patientForm.elements.namedItem('previewConfirmed').checked);
  if (!previewConfirmed) { setStatus('请先预览并勾选患者语言版本确认', 'error'); return; }
  try {
    const previewRevision = await savePatientForm();
    if (!window.confirm('请再次确认：即将发布刚刚保存的患者语言版本。')) return;
    await request(`/api/doctor/visits/${encodeURIComponent(visitId)}/publish`, { method: 'POST', headers: { 'content-type': 'application/json' }, body: JSON.stringify({ previewRevision }) });
    await load(); setStatus('患者小结已由牙医发布', 'success');
  } catch (error) { setStatus(error.message, 'error'); }
});
document.querySelector('#refresh').addEventListener('click', load);
patientForm.addEventListener('input', (event) => {
  if (event.target.name !== 'previewConfirmed') {
    patientForm.elements.namedItem('previewConfirmed').checked = false;
  }
});
load();
