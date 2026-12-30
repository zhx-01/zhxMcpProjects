const $ = selector => document.querySelector(selector);
const thread = $('#thread');
let me, busy = false, savedChat;
function el(tag, text, cls) {
  const node = document.createElement(tag);
  if (text != null) node.textContent = text; // 工具和模型返回的文本不当作 HTML 解析。
  if (cls) node.className = cls;
  return node;
}
async function api(path, body) {
  const res = await fetch('/api/' + path, body === undefined ? {} : {
    method: 'POST', headers: {'Content-Type':'application/json','X-CSRF-TOKEN':me.csrf},
    body: JSON.stringify(body)
  });
  if (res.redirected) { location.href = '/login'; throw Error('请重新登录'); }
  const data = await res.text();
  if (!res.ok) throw Error(data.startsWith('{') && JSON.parse(data).error || '连接失败，请稍后重试');
  return data ? JSON.parse(data) : null;
}
function lock(on) {
  busy = on;
  document.querySelectorAll('main button').forEach(b => b.disabled = on);
}
function bubble(text, cls='') {
  const b = el('div', text, 'bubble '+cls);
  thread.append(b);
  thread.scrollTop = thread.scrollHeight;
  return b;
}
function intro() {
  $('#chat').classList.add('selected'); $('#mine').classList.remove('selected');
  const box = el('div',null,'intro');
  box.innerHTML = '<svg viewBox="0 0 120 80" aria-hidden="true"><g transform="rotate(-12 53 36)"><rect x="8" y="14" width="77" height="49" rx="8" fill="var(--soft)" stroke="currentColor" stroke-width="2"/><path d="M20 29H61M20 39H51M20 49H40" stroke="currentColor" stroke-width="3" stroke-linecap="round"/></g><circle cx="82" cy="44" r="24" fill="currentColor"/><path d="M71 44l8 8 15-17" stroke="white" fill="none" stroke-width="4" stroke-linecap="round"/></svg>';
  box.append(el('h1',me.canDraft?'报销系统还是登不上？':'上次的工单有进展了吗？'),
    el('p',me.canDraft?'选择「SSO 建单」载入排障记录，发送后核对草稿。只有你点击确认，服务台才会正式建单。':'用提交工单时的账号登录，选择「追踪 SSO 工单」查询处理组和状态。办公助手仅提供查询。'));
  thread.replaceChildren(box);
  $('#trace').textContent = '发送问题后，这里会显示工具的输入和返回值。';
}
async function discover() {
  $('#state').textContent='连接中'; $('#state').className=''; $('#tools').replaceChildren();
  $('#count').textContent='';
  try {
    const data=await api('tools');
    $('#server').textContent=data.server; $('#state').textContent='已连接'; $('#state').className='ok';
    $('#count').textContent=data.tools.length;
    data.tools.sort((a,b)=>a.name.localeCompare(b.name)).forEach(t=>{
      const row=el('details',null,'tool'), title=el('summary');
      title.append(el('code', t.name));
      row.append(title,el('p',t.description),el('pre',JSON.stringify(t.inputSchema.properties,null,2)));
      $('#tools').append(row);
    });
  } catch { $('#state').textContent='连接失败'; $('#tools').textContent='检查 8090 服务后点击刷新。'; }
}
function showTrace(steps) {
  const panel=$('#trace');
  panel.replaceChildren();
  if (!steps.length) panel.textContent='本轮未调用工具。';
  steps.forEach(step=>{
    const h=el('div',null,'meta');
    h.append(el('code',step.tool),el('small',step.ms+' ms'));
    panel.append(h,el('small','输入参数'),el('pre',JSON.stringify(step.input,null,2)),
      el('small',step.error?'调用失败':'返回结果'),el('pre',JSON.stringify(step.output,null,2)));
  });
  if (steps.length) document.querySelector('aside').scrollTop=0;
}
function card(title, fields) {
  const box=el('div',null,'card');
  box.append(el('h2',title));
  for (const [label,value] of Object.entries(fields)) {
    const row=el('div',null,'meta');
    row.append(el('span',label),el('p',value)); box.append(row);
  }
  thread.append(box);
  return box;
}
function draft(data) {
  const box=card('工单草稿 · 待确认',{'系统':data.system,'发生时间':data.occurredAt,'故障现象':data.description});
  const foot=el('footer'), button=el('button','确认提交','primary');
  button.id='confirm'; foot.append(button); box.append(foot);
  button.onclick=async()=>{
    if (busy) return;
    lock(true);
    try {
      // 只发送受控的草稿 ID 和确认标记，正文由服务端按归属重新读取。
      const ticket=await api('drafts/'+encodeURIComponent(data.draftId)+'/confirm',{confirmed:true});
      foot.replaceChildren(el('div','已提交 · '+ticket.ticketNo+'　'+ticket.assignee+' / '+ticket.status,'done'));
      box.querySelector('h2').textContent=ticket.title;
    } catch(e) {
      button.textContent='重试确认'; foot.replaceChildren(el('span',e.message,'error'),button);
    } finally {lock(false);thread.scrollTop=thread.scrollHeight;}
  };
}
async function ask(event) {
  event.preventDefault();
  const message=$('#msg').value.trim();
  if (busy || !message) return;
  restoreChat();
  $('.intro')?.remove(); $('#confirm')?.closest('footer').replaceChildren(el('small','已切换问题，旧草稿未提交'));
  $('#msg').value='';bubble(message,'self');lock(true);
  const pending=bubble('正在查询…','from');
  try {
    const result=await api('chat',{message});
    pending.textContent=$('#brand').textContent;
    bubble(result.answer);showTrace(result.trace);
    const record=result.trace.findLast(s=>s.tool==='prepare_ticket' && !s.error && s.output.draftId);
    if (record && me.canDraft) draft(record.output);
  } catch(e) {pending.textContent=e.message;showTrace([]);}
  finally {lock(false);thread.scrollTop=thread.scrollHeight;}
}
$('#mine').onclick=async()=>{
  if ($('#mine').classList.contains('selected')) return;
  savedChat={thread:[...thread.childNodes],trace:[...$('#trace').childNodes]};
  $('#mine').classList.add('selected');$('#chat').classList.remove('selected');
  thread.replaceChildren(el('h2','最近五张正式工单'));lock(true);
  try {
    const data=await api('mine');showTrace(data.trace);
    const rows=data.trace[0].output;
    if (!rows.length) bubble('还没有正式工单。');
    rows.forEach(t=>card(t.ticketNo+'　'+t.title,{'状态':t.status,'处理组':t.assignee}));
  } catch(e) {bubble(e.message,'error');}
  finally {lock(false);}
};
function restoreChat(){
  if (!savedChat) return;
  thread.replaceChildren(...savedChat.thread);
  $('#trace').replaceChildren(...savedChat.trace);
  $('#chat').classList.add('selected'); $('#mine').classList.remove('selected');
  savedChat=null;
}
$('#chat').onclick=restoreChat;
$('#reset').onclick=async()=>{try {await api('reset',{});savedChat=null;$('#msg').value='';intro();}catch(e){bubble(e.message,'error');}};
$('#composer').onsubmit=ask;
$('#msg').onkeydown=e=>{if(e.key==='Enter'&&!e.shiftKey&&!e.isComposing){e.preventDefault();$('#composer').requestSubmit();}};
$('#refresh').onclick=discover;
const examples={sample:'报销系统，2026-12-29 09:30，重新登录后仍报 SSO-401。帮我提交工单。',find:'IT-1001 现在谁在处理？',sso:'我刚才提交的 SSO 工单，现在谁在处理？'};
document.querySelectorAll('[data-action]').forEach(b=>b.onclick=()=>{$('#msg').value=examples[b.dataset.action];$('#msg').focus();});
async function init(){
  me=await api('me');$('#user').textContent=me.user;$('#csrf').value=me.csrf;
  document.body.classList.toggle('office',!me.canDraft);
  $('#inspect').hidden = !me.canDraft;
  document.title=$('#brand').textContent=me.canDraft?'IT 服务台':'企业办公助手';
  $('#other').href=location.protocol+'//'+location.hostname+':'+(me.canDraft?8092:8091)+'/';
  $('#other').textContent=me.canDraft?'打开办公助手 ↗':'打开 IT 服务台 ↗';
  $('[data-action=sample]').hidden=!me.canDraft;
  $('#mode').textContent=me.cloud?'DeepSeek':'直连 MCP';
  $('#tip').textContent=me.cloud?'使用 DeepSeek 选择工具，请勿输入密码或验证码。':'按样例规则选择工具，真实调用工单服务，不请求大模型。';
  intro();lock(false);await discover();
}
init().catch(e=>bubble(e.message,'error'));
