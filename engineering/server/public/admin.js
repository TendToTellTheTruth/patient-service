const form = document.querySelector('#create-visit');
const status = document.querySelector('#admin-status');
const qr = document.querySelector('#patient-qr');
const links = document.querySelector('#visit-links');
const list = document.querySelector('#visit-list');

async function request(path, options) {
  const response = await fetch(path, options); const body = await response.json();
  if (!response.ok) throw new Error(body.error || `HTTP ${response.status}`); return body;
}

function link(label, href) { const a = document.createElement('a'); a.textContent = label; a.href = href; a.target = '_blank'; return a; }
async function loadVisits() {
  const { visits } = await request('/api/admin/visits'); list.replaceChildren();
  visits.forEach((visit) => { const row = document.createElement('tr'); [visit.id, visit.patientName, visit.dentistName, visit.status].forEach((value) => { const cell = document.createElement('td'); cell.textContent = value; row.append(cell); }); list.append(row); });
}

form.addEventListener('submit', async (event) => {
  event.preventDefault(); status.textContent = '正在创建…';
  const body = Object.fromEntries(new FormData(form));
  try {
    const result = await request('/api/admin/visits', { method: 'POST', headers: { 'content-type': 'application/json' }, body: JSON.stringify(body) });
    qr.src = result.qrUrl; qr.classList.remove('hidden'); links.replaceChildren(link('患者 H5', result.patientUrl), link('牙医审核页', result.doctorUrl)); status.textContent = '创建成功'; await loadVisits();
  } catch (error) { status.textContent = error.message; }
});
loadVisits().catch((error) => { status.textContent = error.message; });
