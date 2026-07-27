const form = document.querySelector('#create-visit');
const status = document.querySelector('#admin-status');
const qr = document.querySelector('#patient-qr');
const links = document.querySelector('#visit-links');
const list = document.querySelector('#visit-list');
const stageLabels = {
  created: '建档', previsit: '诊前准备', consultation: '诊中沟通',
  doctor_confirmation: '医生确认', patient_view: '患者查看',
};
const actionLabels = {
  complete_previsit: '患者填写', confirm_identity: '诊室核对',
  use_manual_service: '转人工流程', end_consultation: '结束沟通',
  review_drafts: '审核草稿', publish_summary: '发布小结',
  complete_teach_back: '患者确认', none: '已完成',
};
const statusLabels = {
  ready: '已就绪', pending_identity: '待身份核对', manual_flow: '人工流程',
  in_progress: '沟通中', pending_review: '待审核', pending_publish: '待发布',
  pending_confirmation: '待患者确认', completed: '已完成', completed_not_sent: '未发送',
};

function adminToken() {
  return form.elements.namedItem('adminToken').value.trim();
}

async function request(path, options = {}) {
  const headers = new Headers(options.headers ?? {});
  headers.set('Authorization', `Bearer ${adminToken()}`);
  const response = await fetch(path, { ...options, headers });
  const body = await response.json();
  if (!response.ok) throw new Error(body.error || `HTTP ${response.status}`);
  return body;
}

function link(label, href) {
  const anchor = document.createElement('a');
  anchor.textContent = label; anchor.href = href; anchor.target = '_blank';
  return anchor;
}

function visitUrls(visit) {
  return {
    patient: `/patient.html?token=${encodeURIComponent(visit.publicToken)}`,
    doctor: `/doctor.html?visitId=${encodeURIComponent(visit.id)}&doctorToken=${encodeURIComponent(visit.doctorToken)}`,
  };
}

async function showVisit(visit) {
  const urls = visitUrls(visit);
  links.replaceChildren(
    link('患者 H5', urls.patient),
    link('牙医审核页', urls.doctor),
  );
  const response = await fetch(`/api/admin/visits/${encodeURIComponent(visit.id)}/qr.svg`, {
    headers: { Authorization: `Bearer ${adminToken()}` },
  });
  if (!response.ok) throw new Error('无法读取患者二维码');
  qr.src = URL.createObjectURL(await response.blob());
  qr.classList.remove('hidden');
}

async function loadVisits() {
  const { visits } = await request('/api/admin/visits');
  list.replaceChildren();
  visits.forEach((visit) => {
    const row = document.createElement('tr');
    const urls = visitUrls(visit);
    const values = [
      visit.id,
      visit.patientName,
      `${stageLabels[visit.stage] ?? visit.stage} · ${statusLabels[visit.stageStatus] ?? visit.stageStatus}`,
      visit.pairingCode,
      visit.patientCode,
    ];
    values.forEach((value) => {
      const cell = document.createElement('td'); cell.textContent = value; row.append(cell);
    });
    const action = document.createElement('td');
    const target = visit.stage === 'created' || visit.stage === 'patient_view'
      ? urls.patient : urls.doctor;
    action.append(link(actionLabels[visit.nextAction] ?? visit.nextAction, target));
    const open = document.createElement('button');
    open.type = 'button'; open.className = 'button compact'; open.textContent = '查看入口';
    open.addEventListener('click', () => showVisit(visit).catch((error) => { status.textContent = error.message; }));
    action.append(open); row.append(action); list.append(row);
  });
}

form.addEventListener('submit', async (event) => {
  event.preventDefault(); status.textContent = '正在创建...';
  const body = Object.fromEntries(new FormData(form));
  delete body.adminToken;
  try {
    const result = await request('/api/admin/visits', {
      method: 'POST', headers: { 'content-type': 'application/json' },
      body: JSON.stringify(body),
    });
    await showVisit(result.visit);
    status.textContent = `创建成功，设备配对码：${result.visit.pairingCode}`;
    await loadVisits();
  } catch (error) { status.textContent = error.message; }
});

form.elements.namedItem('adminToken').addEventListener('change', () => {
  loadVisits().catch((error) => { status.textContent = error.message; });
});
loadVisits().catch((error) => { status.textContent = `请输入正确的本地管理员口令：${error.message}`; });
