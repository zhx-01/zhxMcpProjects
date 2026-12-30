const $ = selector => document.querySelector(selector);
const tabs = [...document.querySelectorAll('[data-kind]')];
const kinds = {
  tools: ['tools/call','执行工具'],
  resources: ['resources/read','读取资源'],
  prompts: ['prompts/get','获取提示词']
};
const labels = {
  find_my_ticket: ['按编号查询工单','search'],
  list_my_tickets: ['最近五张工单','list'],
  prepare_ticket: ['准备工单草稿','edit'],
  'itdesk://sso/guide': ['SSO 提单指南','book'],
  ticket_summary: ['整理报障信息','chat']
};
const examples = {
  ticketNo: ['工单号','IT-1001'], system: ['故障系统','报销系统'],
  occurredAt: ['发生时间','2026-12-29 09:30'], description: ['故障现象','重新登录后仍报 SSO-401'],
  issue: ['报障信息','SSO-401']
};
let me, catalog, kind='tools', selected, response, raw=false, busy=false;

// 每次请求都经由当前登录的服务台，浏览器不持有工单服务的凭证。
async function api(path, body) {
  const res = await fetch('/api/'+path, body ? {
    method:'POST', headers:{'Content-Type':'application/json','X-CSRF-TOKEN':me.csrf},
    body:JSON.stringify(body)
  } : {});
  if (res.redirected || [401,403].includes(res.status)) {
    location.reload();
    throw Error('登录已过期，请重新登录。');
  }
  if (!res.ok) throw Error(res.status===400 ? '请核对名称和必填参数。' : '请检查 8090 工单服务是否已启动，再刷新连接。');
  return res.json();
}
function lock(on) {
  busy=on;
  document.querySelectorAll('button,input').forEach(el=>el.disabled=on);
}
function showError(message='') {
  $('#error').textContent=message;
  $('#error').hidden=!message;
}
// 用文本节点高亮 JSON，避免把工单内容当成 HTML 执行。
function print(el,value) {
  const text=JSON.stringify(value,null,2);
  el.replaceChildren();
  let cursor=0;
  for(const m of text.matchAll(/"(?:[^"\\]|\\.)*"/g)) {
    el.append(text.slice(cursor,m.index));
    const token=document.createElement('span');
    cursor=m.index+m[0].length;
    token.className=text[cursor]===':'?'key':'val';
    token.textContent=m[0];
    el.append(token);
  }
  el.append(text.slice(cursor));
}
function id(item) { return item.uri || item.name; }
function selectType(next) {
  kind=next;
  tabs.forEach(t=>t.setAttribute('aria-pressed',String(t.dataset.kind===kind)));
  const list=$('#catalog');
  list.replaceChildren();
  for(const item of catalog[kind]) {
    const key=id(item), [title,icon]=labels[key] || [key,'ticket'];
    const btn=document.createElement('button');
    // 图标只引用本页定义的固定符号，名称和标识均按纯文本渲染。
    btn.innerHTML='<svg aria-hidden="true"><use/></svg><span><b></b><code></code></span>';
    btn.querySelector('use').setAttribute('href','#'+icon);
    btn.querySelector('b').textContent=title;
    btn.querySelector('code').textContent=key;
    btn.onclick=()=>selectItem(item,btn);
    list.append(btn);
  }
  list.querySelector('button')?.click();
}
function selectItem(item,btn) {
  selected=item;
  for(const b of $('#catalog').children) b.setAttribute('aria-pressed',String(b===btn));
  $('#title').textContent=labels[id(item)]?.[0] || id(item);
  $('#hint').textContent=kind==='tools' ? (item.annotations?.readOnlyHint?'只读':'仅写草稿') :
    (kind==='resources'?'纯文本':'模板');
  $('#description').textContent=kind==='resources' ? item.uri :
    (kind==='prompts' ? '将报障信息填入模板，查看返回的消息。此操作不调用模型。' : item.description);
  $('#action').textContent=kinds[kind][1];
  $('#method').textContent=kinds[kind][0];
  const fields=$('#fields');
  fields.replaceChildren();
  // 从 MCP 发现结果读取字段和必填项，示例值仅用于预填。
  const schema=item.inputSchema || item.arguments;
  $('#schema').open=false;
  $('#schema').hidden=!schema;
  if(schema) print($('#schema pre'),schema);
  const params=kind==='tools'?Object.keys(schema.properties).map(name=>({
    name,required:schema.required?.includes(name)
  })):(item.arguments||[]);
  for(const {name,required} of params) {
    const [labelText,example]=examples[name] || [name,''];
    const label=document.createElement('label'), title=document.createElement('span');
    const code=document.createElement('em'),input=document.createElement('input');
    title.textContent=labelText;
    code.textContent=name;
    title.append(code);
    input.name=name; input.required=!!required; input.value=example;
    input.maxLength=({system:40,description:300})[name] || 500;
    label.append(title,input);
    fields.append(label);
  }
  preview();
}
function request() {
  const args=Object.fromEntries(new FormData($('#run')));
  const params=kind==='resources'?{uri:selected.uri}:{name:selected.name,arguments:args};
  return {method:kinds[kind][0],params};
}
function preview() {
  response=null; raw=false;
  showError();
  $('#status').textContent=$('#duration').textContent='';
  $('#raw').hidden=true;
  $('#result').className='empty';
  $('#result').textContent='点击「'+kinds[kind][1]+'」查看结果。';
  print($('#request'),request().params);
}
function display() {
  const box=$('#result');
  $('#raw').textContent=raw?'查看正文':'原始响应';
  if(raw) return print(box,response);
  // 工单工具通过首个文本块返回业务 JSON，资源和提示词直接展示原文。
  const text=kind==='tools'?response.content[0].text:kind==='resources'?
    response.contents[0].text:response.messages[0].content.text;
  if(kind==='tools' && !response.isError) {
    try { print(box,JSON.parse(text)); return; } catch { /* 兼容纯文本工具结果 */ }
  }
  box.textContent=text;
}
async function run(event) {
  event.preventDefault();
  if(busy) return;
  preview();
  // 先收集参数再禁用表单，防止浏览器忽略禁用字段。
  const body=request(),start=performance.now();
  lock(true);
  $('#result').textContent='正在请求工单服务…';
  try {
    response=await api('inspector',body);
    $('#duration').textContent=Math.round(performance.now()-start)+' ms';
    $('#status').textContent=response.isError?'调用失败':'调用成功';
    $('#status').className=response.isError?'bad':'ok';
    $('#result').className=response.isError?'bad':'';
    $('#raw').hidden=false;
    display();
  } catch(e) {
    $('#result').className='bad';
    $('#result').textContent=e.message;
    $('#state').textContent='请刷新';
    $('#state').className='bad';
  } finally { lock(false); }
}
async function load() {
  lock(true);
  showError();
  $('#state').textContent='连接中';
  $('#state').className='';
  try {
    me=await api('me');
    $('#user').textContent=me.user;
    catalog=await api('inspector');
    const order=Object.keys(labels);
    catalog.tools.sort((a,b)=>order.indexOf(a.name)-order.indexOf(b.name));
    const first=tabs.find(t=>catalog[t.dataset.kind].length);
    if(!first) throw Error('服务未返回可调试的项目，请检查服务配置。');
    $('#server').textContent=catalog.server;
    $('#state').textContent='已连接';
    $('#state').className='ok';
    for(const t of tabs) {
      const count=catalog[t.dataset.kind].length;
      t.querySelector('small').textContent=count;
      t.hidden=!count;
    }
    $('.workbench').hidden=false;
    selectType(catalog[kind].length?kind:first.dataset.kind);
  } catch(e) {
    $('.workbench').hidden=true;
    $('#state').textContent='连接失败';
    $('#state').className='bad';
    showError(e.message);
  } finally { lock(false); }
}
tabs.forEach(t=>t.onclick=()=>selectType(t.dataset.kind));
$('#run').onsubmit=run;
$('#run').oninput=preview;
$('#reload').onclick=load;
$('#raw').onclick=()=>{raw=!raw;display();};
load();
