const visitId = new URLSearchParams(location.search).get('visitId');
const status = document.querySelector('#doctor-status');
const visitStatus = document.querySelector('#visit-status');
const doctorForm = document.querySelector('#doctor-draft');
const patientForm = document.querySelector('#patient-draft');
let visit;

async function request(path, options) { const response = await fetch(path, options); const body = await response.json(); if (!response.ok) throw new Error(body.error || `HTTP ${response.status}`); return body; }
function setStatus(message, type = '') { status.textContent = message; status.className = `notice ${type}`.trim(); }
function fill(form, values) { if (!values) return; Object.entries(values).forEach(([key, value]) => { const field = form.elements.namedItem(key); if (field) field.value = Array.isArray(value) ? value.join('\n') : value; }); }
function summaryRow(label, value) { const row = document.createElement('div'); row.className = 'summary-row'; const l = document.createElement('div'); l.className = 'summary-label'; l.textContent = label; const v = document.createElement('div'); v.className = 'summary-value'; v.textContent = value || '—'; row.append(l, v); return row; }

function render() {
  visitStatus.textContent = visit.status;
  const intake = document.querySelector('#intake-summary'); intake.replaceChildren();
  const values = visit.intake || {};
  [['本次目标', values.goal], ['症状与关注', values.concerns], ['既往牙科操作', values.previousDental], ['疾病史', values.medicalHistory], ['过敏', values.allergies], ['用药', values.medications], ['麻醉问题', values.anesthesiaIssues], ['出血风险', values.bleedingRisk]].forEach(([label, value]) => intake.append(summaryRow(label, value)));
  document.querySelector('#conversation-evidence').textContent = visit.conversation.length ? visit.conversation.map((line) => `${line.speaker === 'doctor' ? '牙医' : '患者'} · ${line.sourceLanguage}\n${line.transcript}\n译文：${line.translation}`).join('\n\n') : '尚无最终对话';
  fill(doctorForm, visit.doctorDraft); fill(patientForm, visit.patientDraft);
  const entities = document.querySelector('#critical-entities'); entities.replaceChildren();
  (visit.criticalEntities || []).forEach((label, index) => { const wrapper = document.createElement('label'); wrapper.className = 'check'; const input = document.createElement('input'); input.type = 'checkbox'; input.value = label; input.id = `entity-${index}`; input.checked = Boolean(visit.criticalEntitiesConfirmed); const span = document.createElement('span'); span.textContent = label; wrapper.append(input, span); entities.append(wrapper); });
  setStatus(`${visit.patientName} · ${visit.dentistName}`, 'success');
}

async function load() { if (!visitId) { setStatus('缺少 visitId', 'error'); return; } try { visit = (await request(`/api/doctor/visits/${encodeURIComponent(visitId)}`)).visit; render(); } catch (error) { setStatus(error.message, 'error'); } }
async function saveForm(form, route) { const body = Object.fromEntries(new FormData(form)); if ('teachBackQuestions' in body) body.teachBackQuestions = body.teachBackQuestions.split('\n').map((line) => line.trim()).filter(Boolean); await request(`/api/doctor/visits/${encodeURIComponent(visitId)}/${route}`, { method: 'PUT', headers: { 'content-type': 'application/json' }, body: JSON.stringify(body) }); await load(); }

doctorForm.addEventListener('submit', async (event) => { event.preventDefault(); try { await saveForm(doctorForm, 'doctor-draft'); setStatus('医生记录草稿已保存', 'success'); } catch (error) { setStatus(error.message, 'error'); } });
patientForm.addEventListener('submit', async (event) => { event.preventDefault(); try { await saveForm(patientForm, 'patient-draft'); setStatus('患者小结草稿已保存，尚未发布', 'success'); } catch (error) { setStatus(error.message, 'error'); } });
document.querySelector('#generate-drafts').addEventListener('click', async () => { try { await request(`/api/doctor/visits/${encodeURIComponent(visitId)}/drafts`, { method: 'POST', headers: { 'content-type': 'application/json' }, body: '{}' }); await load(); setStatus('草稿已生成，必须由牙医修改确认', 'success'); } catch (error) { setStatus(error.message, 'error'); } });
document.querySelector('#confirm-entities').addEventListener('click', async () => { const labels = [...document.querySelectorAll('#critical-entities input:checked')].map((input) => input.value); try { await request(`/api/doctor/visits/${encodeURIComponent(visitId)}/confirm-entities`, { method: 'POST', headers: { 'content-type': 'application/json' }, body: JSON.stringify({ labels }) }); setStatus('关键实体已由牙医确认', 'success'); } catch (error) { setStatus(error.message, 'error'); } });
document.querySelector('#publish-summary').addEventListener('click', async () => { try { await saveForm(patientForm, 'patient-draft'); await request(`/api/doctor/visits/${encodeURIComponent(visitId)}/publish`, { method: 'POST', headers: { 'content-type': 'application/json' }, body: '{}' }); await load(); setStatus('患者小结已由牙医发布', 'success'); } catch (error) { setStatus(error.message, 'error'); } });
document.querySelector('#refresh').addEventListener('click', load);
load();
