// Throwaway #11. Keep the approved navigation; vary only the review surface.
const layouts = {
  A:['Inline','Expand one action inside the summary. Check the document above it before committing.'],
  B:['Focused','One dedicated review with a persistent action and amount.'],
  C:['Guided','Choose inputs, inspect the frozen request, then commit.']
};
const $ = s=>document.querySelector(s);
const today='2026-10-12', company='America/New_York';
const sampleDate=v=>v?new Date(v+'T12:00:00').toLocaleDateString():'None';
const viewOnly=()=>state.scenario==='read';
const num=x=>Number(String(x??0).replace(new Intl.NumberFormat().format(1.1)[1],'.'));
const cents=x=>Math.round(x*100)/100;
const change=(o,k,n)=>cents(num(o[k])*(o[k+'Unit']==='%'?n/100:1));
function adjusted(n,o){
  if(n<=0)return n;
  const discounted=Math.max(0,cents(n-change(o,'discount',n)));
  return cents(discounted+change(o,'surcharge',discounted));
}
// Illustrative local preview only; residual-cent allocation and ties need upstream vectors.
function pricing(d){
  const lines=d.lines.map(l=>adjusted(cents(num(l.quantity)*num(l.rate)),l));
  const positive=lines.reduce((s,x)=>s+Math.max(0,x),0);
  const subtotal=cents(lines.reduce((s,x)=>s+x,0));
  const base=cents(adjusted(positive,d)+subtotal-positive);
  const rate=state.scenario==='exempt'?0:num(d.tax);
  const tax=cents(lines.reduce((s,x,i)=>s+(d.lines[i].taxable==='Yes'?cents((x>0?x*adjusted(positive,d)/positive:x)*rate/100):0),0));
  return {lines,subtotal,base,tax,total:cents(base+tax)};
}
function totals(d){
  const p=pricing(d);
  return `<div class="notice">Lines ${money(p.subtotal)}<br>After document adjustments ${money(p.base)}<br>Tax ${state.scenario==='exempt'?'(exempt)':esc(d.tax||0)+'%'} · ${money(p.tax)}<br><strong>Total ${money(p.total)}</strong></div>`;
}
const target=()=>state.flow?.values||state.lineDraft||state.editor;
function field(key,label,options='text'){
  const v=target()[key]??'';
  const attrs=`id="f-${key}" data-key="${key}" aria-describedby="err-${key}"`;
  const control=Array.isArray(options)?`<select ${attrs} ${key==='zones'?'multiple':''}>${options.map(x=>`<option value="${esc(x)}" ${(Array.isArray(v)?v.includes(x):v===x)?'selected':''}>${esc(x||'Choose…')}</option>`).join('')}</select>`:
    options==='area'?`<textarea ${attrs}>${esc(v)}</textarea>`:`<input ${attrs} ${options==='decimal'?'inputmode="decimal"':`type="${options}"`} value="${esc(v)}">`;
  return `<label class="field">${label}${control}<span class="error" id="err-${key}"></span></label>`;
}
const errors='<div id="errors" tabindex="-1" class="error"></div>';
function valid(e){
  const items=Object.entries(e).filter(([,v])=>v);
  app.querySelectorAll('[data-key]').forEach(x=>{
    const error=e[x.dataset.key]||'';
    x.setAttribute('aria-invalid',!!error);
    $('#err-'+x.dataset.key).textContent=error;
  });
  $('#errors').innerHTML=items.map(([key,msg])=>`<p><a href="#f-${key}">${esc(msg)}</a></p>`).join('');
  if(items.length)$('#errors').focus();
  return !items.length;
}
const decimal=(v,optional=false)=>optional&&!String(v??'').trim()||/^[+-]?(?:\d+(?:[.,]\d*)?|[.,]\d+)$/.test(String(v).trim())&&Number.isFinite(num(v));
const adjustments=()=>['discount','surcharge'].map((k,i)=>field(k,i?'Surcharge':'Discount','decimal')+field(k+'Unit',i?'Surcharge unit':'Discount unit',['USD','%'])).join('');
const adjustmentErrors=o=>Object.fromEntries(['discount','surcharge'].map(k=>[k,!decimal(o[k],true)||num(o[k])<0?`Enter a nonnegative ${k}.`:'']));
const context='Riverside Workshop · Job 1042';
const lineRow=(l,p)=>`<strong>${esc(l.description)}</strong><br>${esc(l.quantity)} × ${money(num(l.rate))} → ${money(p)} · ${l.taxable==='Yes'?'taxable':'untaxed'}`;
documentEditorScreen=function(){
  const d=state.editor,p=pricing(d);
  return `${action('← Cancel','cancelDocument')}<h1>Edit ${esc(d.number||d.kind)}</h1>${context}${errors}
    <h2>Details</h2>${field('title','Title · required')}${d.kind==='Invoice'?field('date','Invoice date · required','date')+field('due','Due date · blank for no due date','date'):field('through','Valid through','date')}
    ${field('notes','Notes','area')}<h3>Custom Fields</h3>
    ${field('po','Purchase order · required')}${!d.po?'<small>New requirement. Complete on creation or next online details save; unrelated offline updates may defer it.</small>':''}
    ${field('instructions','Access instructions','area')}${field('pressure','Pressure · 2 decimal places','decimal')}${field('visit','Follow-up','date')}
    ${field('tested','Pressure tested',['','Yes','No'])}${field('area','Area',['','Plant','Workshop'])}${field('zones','Zones · multiple',['North','South','West'])}
    <h2>Line items</h2>${d.lines.map((l,i)=>button(lineRow(l,p.lines[i]),`data-edit-line="${i}"`,'job')).join('')||'No lines · zero total allowed'}
    <div class="row">${action('Pricebook','pricebook')}${action('Custom line','customLine')}</div>
    <h2>Totals & terms</h2>${adjustments()}${state.scenario==='exempt'?'Customer exempt · tax forced to zero':field('tax','Tax rate %','decimal')}
    <div id="preview">${totals(d)}</div>${field('terms','Terms','area')}`;
};
lineEditorScreen=function(){
  return `${action('← Cancel line','leaveLine')}<h1>Line item</h1>${errors}
    ${field('description','Description')}${field('quantity','Quantity · positive','decimal')}${field('rate','Signed unit price · USD','decimal')}
    ${field('taxable','Taxable',['No','Yes'])}${adjustments()}<p>Negative lines cannot have adjustments.</p>
    ${state.lineIndex!==null?action('Remove line from draft','removeLine'):''}`;
};
const billingList=billingSection;
billingSection=function(){
  const list=billingList();
  return viewOnly()?list.replace(/<button [^>]*data-action="(?:estimate|newInvoice)"[^>]*>[^<]*<\/button>/g,''):list;
};
handlers.leaveLine=()=>review('Discard line edits?','Keep editing or return to the document draft.',handlers.cancelLine);
handlers.applyLine=()=>{
  const l=state.lineDraft,e=adjustmentErrors(l);
  if(!decimal(l.quantity)||num(l.quantity)<=0)e.quantity='Enter a positive quantity.';
  if(!decimal(l.rate))e.rate='Enter a signed USD price.';
  if(num(l.rate)<0&&(num(l.discount)||num(l.surcharge)))e.discount='Remove both adjustments on a negative line.';
  if(!valid(e))return false;
  if(state.lineIndex===null)state.editor.lines.push(l);else state.editor.lines[state.lineIndex]=l;
  handlers.cancelLine();
};
handlers.saveDocument=()=>{
  const d=state.editor,e=adjustmentErrors(d),p=pricing(d);
  if(!d.title.trim())e.title='Enter a title.';
  if(d.kind==='Invoice'&&!d.date)e.date='Choose an Invoice date.';
  if(!d.po?.trim()&&(connected()||!d.number||d.po!==currentDocument().po))e.po='Enter the required purchase order.';
  if(d.pressure&&(!decimal(d.pressure)||/[.,]\d{3}/.test(d.pressure)))e.pressure='Use at most two decimal places for pressure.';
  if(!decimal(d.tax,true)||num(d.tax)<0)e.tax='Check the tax rate.';
  if(!Number.isFinite(p.total)||p.base<0||p.total<0)e.discount='Check lines and adjustments: totals must be finite and nonnegative.';
  if(!valid(e))return false;
  const i=state.documents.findIndex(x=>x.id===d.id);
  if(i<0)state.documents.push(d);else state.documents[i]=d;
  selectDocument(d.id);state.editor=null;
  queueDocument(i<0?'Create document':'Edit document','Pending sync · PDF source must be checked again');
};
const due=d=>cents(total(d)-(d.paid||0));
const actions={
  payment:'Record payment',send:'Request delivery',retry:'Retry same Delivery',download:'Download PDF',
  generate:'Request new PDF',accept:'Record acceptance',convert:'Convert to Draft Invoice',
  revert:'Revert conversion',finalize:'Finalize Invoice',status:'Change status',resolve:'Submit revised edit'
};
function launch(key,reason=''){
  return reason?`<button disabled>${actions[key]}</button><small>${reason}</small>`:button(actions[key],`data-start="${key}"`,'wide');
}
function summary(d){
  const inv=d.kind==='Invoice',p=pricing(d),locked=d.paid>0;
  const pending=state.queue.filter(x=>x.docId===d.id||d.id==='invoice'&&x.unknown);
  return `${action('← Billing','backBilling')}<h1>${esc(d.number||'New '+d.kind)} · ${esc(d.title)}</h1>${context}
    <p><span class="badge">${esc(d.status)}</span> ${inv?`${sampleDate(d.date)} · Due ${sampleDate(d.due)}`:`Valid through ${sampleDate(d.through)}`}</p>
    ${pending.map(q=>`<div class="notice">${esc(q.title)} · ${esc(q.detail)}<br>${q.commercial?button('Review conflict','data-start="resolve"'):go('Sync activity','sync')}</div>`).join('')}
    ${d.lines.map((l,i)=>`<p>${lineRow(l,p.lines[i])}</p>`).join('')}${totals(d)}
    ${inv?`<p>Applied ${money(d.paid||0)} · Outstanding ${money(due(d))}</p>`:''}
    <details><summary>Notes, terms & Custom Fields</summary>${esc(d.notes)}<p>${esc(d.terms)}</p>
    ${['po','instructions','pressure','visit','tested','area','zones'].map((k,i)=>`${['Purchase order','Instructions','Pressure','Follow-up','Tested','Area','Zones'][i]}: ${esc(d[k]||'—')}<br>`).join('')}
    ${d.number?'Retired · Route: West (history only)':''}</details>
    ${d.number?'<p>Delivery · Failed · no automatic retry</p>':''}
    ${state.flow?'':viewOnly()?'<p>View only</p>':pending.length?'<p>Review pending work in Sync before repeating this action. Reset the study to try another case.</p>':`
    <div class="stack">${locked?'<p>Active settlement locks edits and manual status.</p>':action('Edit','editDocument')}
    ${inv?launch('payment',d.status==='Draft'?'Finalize first.':due(d)<=0?'Nothing outstanding.':'')+
      (d.status==='Draft'?launch('finalize'):launch('status',locked?'Active settlement.':''))+
      (d.source?launch('revert',locked?'Unwind settlement and related Credit/refund dependencies first.':''):''):
      launch('accept')+launch('status')+launch('convert')}
    <h2>PDF & Delivery</h2>${launch('generate')}${launch('download')}${launch('send')}${launch('retry')}</div>`}`;
}
function start(key){
  const d=currentDocument();
  state.flow={key,step:0,values:{amount:due(d).toFixed(2),date:today,method:'',pdf:'v3 · current',
    recipient:'accounts@riverside.example',copy:'office@service.example',subject:d.number+' · '+d.title,
    plain:'Please see the attached document.',html:'<p>Please see the attached document.</p>',extra:'None',
    status:d.kind==='Estimate'?'Sent':'Void',po:d.po||'',ack:''}};
  render();
}
function inputs(key,d,v){
  const pdf=field('pdf','Exact PDF version',['v3 · current','v2 · stale'])+`<div id="pdf-note">${pdfNote(v,d)}</div>`;
  const confirmOld=v.pdf.includes('stale')?field('ack','Audited confirmation',['','Use this exact stale PDF']):'';
  switch(key){
    case 'payment':return `<p>Collected externally · outstanding ${money(due(d))}. No card credentials.</p>`+
      field('amount','Amount · USD','decimal')+field('date','Payment date · company time','date')+
      field('method','Payment method · required',['','Cash','Check','Card','Bank Transfer','Other'])+field('other','Describe if Other')+
      field('reference','Reference · optional')+field('note','Note · optional','area');
    case 'download':return pdf+confirmOld;
    case 'send':return pdf+confirmOld+field('recipient','Recipients · comma separated')+field('copy','Copy defaults · removable')+
      field('subject','Subject')+field('plain','Plain text','area')+field('html','HTML source','area')+
      field('extra','Additional document Files',['None','seal.png · 2 MiB','report.pdf · 15 MiB'])+'Up to 10 eligible extras · 15 MiB including PDF.';
    case 'convert':return `<p>Paired purchase order: ${esc(d.po||'Missing')} · Invoice-only default: Standard.</p>`+
      (!d.po?field('po','Required Invoice purchase order · Invoice Edit granted'):'');
    case 'status':return field('status','Permitted transition',d.kind==='Estimate'?['Sent','Declined']:['Void','Sent','Draft']);
    case 'resolve':return `<p>The server changed the title while you edited the terms. Choose each value before resubmitting the whole Invoice.</p>`+
      conflictFields().map(({key,label,original,server,mine})=>`<section class="compare"><h3>${label}</h3>
        Original: ${esc(original)}<br>Server: ${esc(server)}<br>Yours: ${esc(mine)}
        ${field(key,`Use for ${label.toLowerCase()}`,['','Server','Mine'])}</section>`).join('')+
      action('Discard local edit','dropCommercial');
    default:return '';
  }
}
function pdfNote(v,d){
  const old=v.pdf.includes('stale');
  return `<p>${old?'Stale · Oct 10 · earlier title and prices. Confirmation is audited.':'Oct 12 · reviewed source'} · 1 MiB · ${esc(d.number)}
    ${d.kind==='Invoice'?` · Applied ${money(old?0:d.paid||0)} · Due ${money(old?200:due(d))}`:''}</p>`;
}
function effect(k,d,v){
  const data={
    payment:`Immutable receipt · ${money(num(v.amount))} · ${esc(v.method||'Method not selected')} ${v.method==='Other'?esc(v.other):''} · ${sampleDate(v.date)}<br>${esc(v.reference||'')} ${esc(v.note||'')}<p>Record only. If the full amount no longer fits, it is rejected, never reduced or redirected.</p>`,
    send:`From service@example.org · one Delivery per recipient: ${esc([v.recipient,v.copy].filter(Boolean).join(', '))}<br>${esc(v.subject)}<p>${esc(v.plain)}</p>${esc(v.html)}<br>${esc(v.pdf)} · ${esc(v.extra)}<p>Frozen message and attachments. Acceptance is not delivery. Duplicates are possible.</p>`,
    retry:`Failed · Oct 11, 10:04 · permanent failure after 1 attempt · no next attempt. Same message ID M42, sender service@example.org → billing@example.org, subject ${esc(d.number)}, plain “Enclosed”, HTML &lt;p&gt;Enclosed&lt;/p&gt;, PDF v2 + seal.png. Unchanged snapshot and retry budget. Duplicate possible. Accepted requests need a new send; Cancelled is terminal.`,
    download:`${esc(v.pdf)} only. No generation or substitution.`,
    generate:`Request rendering on the server for this reviewed revision, current presentation and opted-in fields. Drift blocks generation. No email.`,
    accept:`Record the Customer’s agreement manually: ${esc(d.status)} → Accepted. Email is not acceptance. No conversion.`,
    convert:`New numbered Draft Invoice · same Customer and Job · current content, paired fields (${esc(v.po)}) and current date/due defaults. Source becomes hidden and immutable. Comments, Files and Tags move; PDFs and Delivery history stay. Review the Draft after sync. No finalization, email or Payment.`,
    revert:`Cycle ${d.cycle||7} · ${esc(d.source)} returns to Draft with current shared values and original Estimate-only data. This Invoice retires with Invoice-only data. Comments, Files and Tags move back; PDF and Delivery history stay. Unresolved settlement, Credit/refund dependencies or a changed cycle block the whole action.`,
    finalize:`Draft → ${total(d)?'Invoiced':'Paid · no receipt'}. No email or Payment.`,
    status:`${esc(d.status)} → ${esc(v.status)}. ${v.status==='Void'?'Remove from receivables, block settlement and sending. New PDFs marked VOID. Reversible.':'No email or Payment.'}`,
    resolve:k==='resolve'?conflictFields().map(({key,label,server,mine})=>`${label}: ${esc(v[key]==='Server'?server:v[key]==='Mine'?mine:'Not selected')}`).join('<br>')+
      '<p>Other fields stay unchanged. Submit the complete Invoice against the reviewed server revision. No blocked follow-ups.</p>':''
  };
  return `<div class="notice">${data[k]}</div>`;
}
function record(d){
  return `<strong>${esc(d.number)} · ${esc(d.title)}</strong><p>${context} · ${money(total(d))} · ${esc(d.status)}</p><small>Company time · ${company} · ${sampleDate(today)}</small>`;
}
const commitLabel=()=>actions[state.flow.key];
const commitButton=()=>action(commitLabel(),'commitReview','primary');
const queueNote=()=>state.flow.key==='download'?'Read-only · cached version':(connected()?'Local request · await confirmation':'Offline · queue for later; no effect yet');
function VariantA(d,form,receipt){
  return summary(d)+`<section class="hero" id="reviewArea">${action('Close','closeReview')}<h2>${commitLabel()}</h2>${record(d)}${form}${receipt}<p>${queueNote()}</p>${commitButton()}</section>`;
}
function VariantB(d,form,receipt){
  return `${action('← Document','closeReview')}<h1>${commitLabel()}</h1>${record(d)}${form}<h2>Review effect</h2>${receipt}`;
}
function VariantC(d,form,receipt){
  return `${action('← Cancel','closeReview')}<h1>${state.flow.step?'2 · Confirm request':'1 · Check details'}</h1>${record(d)}<h2>${commitLabel()}</h2>`+
    (state.flow.step?receipt+action('Change details','previousStep'):form+'<p>Check this record before reviewing the consequences.</p>');
}
documentScreen=function(){
  const d=currentDocument(),f=state.flow;
  if(!f)return summary(d);
  return ({A:VariantA,B:VariantB,C:VariantC})[state.sectionStudy](d,errors+inputs(f.key,d,f.values),`<div id="receipt">${effect(f.key,d,f.values)}</div>`);
};
function reviewFooter(){
  if(!state.flow||state.sectionStudy==='A')return '';
  const next=state.sectionStudy==='C'&&!state.flow.step;
  return `<div class="editor-actions"><small>${queueNote()}</small>${next?action('Review','nextStep','primary'):commitButton()}</div>`;
}
function checkReview(){
  const {key:k,values:v}=state.flow,e={};
  if(k==='payment'){
    if(!decimal(v.amount)||/[.,]\d{3}/.test(v.amount)||num(v.amount)<=0||num(v.amount)>due(currentDocument()))e.amount='Enter more than zero, up to outstanding, in cents.';
    if(!v.date||v.date>today)e.date='Choose today or a past date.';
    if(!v.method)e.method='Choose a Payment method.';
    if(v.method==='Other'&&!v.other?.trim())e.other='Describe the method.';
  }
  if(['send','download'].includes(k)&&v.pdf.includes('stale')&&!v.ack)e.ack='Confirm this stale version or select the current PDF.';
  if(k==='send'){
    for(const name of ['recipient','copy'])if((name==='recipient'||v[name])&&v[name].split(',').some(x=>!/^[^\s@]+@[^\s@]+$/.test(x.trim())))e[name]='Check '+name+' addresses.';
    if(v.extra.includes('15 MiB'))e.extra='16 MiB with PDF exceeds 15 MiB.';
  }
  if(k==='convert'&&!v.po.trim())e.po='Complete the required Invoice field.';
  if(k==='resolve'){
    for(const {key,label} of conflictFields())if(!v[key])e[key]=`Choose a value for ${label.toLowerCase()}.`;
    if(conflictFields().every(({key})=>v[key]==='Server'))e.terms='No changes to submit. Use Discard local edit to keep the server version.';
  }
  return valid(e);
}
function leaveReview(page){
  const leave=()=>{state.flow=null;state.page=page;};
  if(state.flow.dirty)review('Discard unsaved changes?','Cancel to keep editing.',leave);
  else {leave();render();}
}
function conflictFields(){
  return state.queue.find(q=>q.commercial).fields;
}
function clearConflict(choices={}){
  const d=currentDocument();
  for(const {key,server,mine} of conflictFields())d[key]=choices[key]==='Mine'?mine:server;
  state.queue=state.queue.filter(q=>!q.commercial);d.pending=false;
}
Object.assign(handlers,{
  closeReview:()=>{leaveReview('document');return false;},
  previousStep:()=>{state.flow.step=0;},
  nextStep:()=>{if(!checkReview())return false;state.flow.step=1;},
  dropCommercial:()=>review('Discard local terms?','Keep the server title and terms. Net 14 will be lost.',()=>{clearConflict();state.flow=null;}),
  commitReview:()=>{
    if(!state.flow.step&&!checkReview())return false;
    const {key,values:v}=state.flow;
    if(key==='download'){state.download=v.pdf;tell('Simulated download · '+v.pdf);}
    else{
      if(key==='resolve')clearConflict(v);
      queueDocument(actions[key],['send','retry'].includes(key)?'Pending send · not delivered':key==='payment'?money(num(v.amount))+' pending · balance unchanged':'Pending sync · no server confirmation');
      state.queue.at(-1).reviewed=structuredClone(key==='resolve'?currentDocument():v);
      if(key==='convert')state.conversion=state.queue.at(-1);
    }
    state.flow=null;
  }
});
handlers.confirmConversion=()=>{
  const request=state.conversion;
  const index=state.documents.findIndex(d=>d.id===request.docId);
  const source=state.documents[index];
  const watching=state.page==='document'&&state.activeDocument===source.id&&!state.flow;
  const invoice={...source,id:'converted',kind:'Invoice',number:'INV-0186',source:source.number,
    cycle:8,status:'Draft',pending:false,date:today,due:'',po:request.reviewed.po};
  state.documents[index]=invoice;
  state.queue=state.queue.filter(q=>q!==request);
  state.conversion=null;
  if(watching)selectDocument(invoice.id);
  else state.invoiceNotice=true;
};
handlers.openConverted=()=>{
  const open=()=>{state.flow=state.editor=state.lineDraft=null;state.invoiceNotice=false;selectDocument('converted');};
  if(state.editor||state.flow?.dirty){
    review('Discard unsaved changes?','Cancel to keep editing or discard changes to open the Invoice.',open);
    return false;
  }
  open();
};
function afterPaint(){
  $('#confirm-conversion')?.remove();
  if(state.conversion)$('#reset').insertAdjacentHTML('afterend',button('Simulate server confirmation of conversion','id="confirm-conversion" data-action="confirmConversion"'));
  if(state.invoiceNotice&&state.page!=='connect'){
    $('.connection').insertAdjacentHTML('afterend',`<div class="notice" role="status">EST-0092 converted · Draft INV-0186 ${action('Open Invoice','openConverted')}</div>`);
  }
  const area=$('#reviewArea');
  if(area){
    for(const el of app.querySelectorAll('.content> *:not(#reviewArea) button,.content>.back,.content>button'))el.disabled=true;
    $('.content').scrollTop=area.getBoundingClientRect().top-$('.content').getBoundingClientRect().top-8;
  }
}
document.addEventListener('click',event=>{
  const el=event.target.closest('[data-start]');
  if(el)start(el.dataset.start);
});
document.addEventListener('input',event=>{
  const el=event.target,k=el.dataset.key;
  if(!k)return;
  target()[k]=el.multiple?[...el.selectedOptions].map(x=>x.value):el.value;
  if(state.flow){
    const f=state.flow;f.dirty=true;
    if(k==='pdf'){f.values.ack='';render();$('#f-pdf').focus();return;}
    if($('#receipt'))$('#receipt').innerHTML=effect(f.key,currentDocument(),f.values);
  }
  if($('#preview')){
    $('#preview').innerHTML=totals(state.editor);
    $('.editor-actions span').textContent=money(total(state.editor))+' · not yet saved';
  }
  $('#state').textContent=JSON.stringify(state,null,2);
});
const original=structuredClone(state);
function fixture(scenario){
  Object.assign(state,structuredClone(original),{scenario,flow:null,conversion:null,invoiceNotice:false,section:'Billing',sectionStudy:state.sectionStudy});
  const d=currentDocument();
  Object.assign(d,{status:'Invoiced',tax:8.25,discount:10,discountUnit:'%',po:'PO-145',paid:scenario==='paid'?50:0});
  if(d.paid)d.status='Partially Paid';
  d.lines[0].taxable='Yes';
  const draft=makeDocument('draft','Invoice','INV-0185','Pressure test',[{...catalog[2]}]);
  draft.po='PO-146';state.documents.push(draft);
  if(scenario==='conflict'){
    d.pending=true;state.queue.push({title:'Terms · INV-0184',group:'Needs attention',commercial:true,docId:d.id,detail:'Server title changed. Whole edit blocked.',fields:[
      {key:'title',label:'Title',original:d.title,server:'Pump & seal inspection',mine:d.title},
      {key:'terms',label:'Terms',original:d.terms,server:d.terms,mine:'Net 14'}
    ]});
  }
  render();
}
const oldRecovery=recoveryScreen;
recoveryScreen=function(){
  return state.queue[state.recoveryIndex]?.commercial?`${go('← Sync','sync')}<h1>Commercial conflict</h1>${button('Open affected Invoice','data-document="invoice"')}`:oldRecovery();
};
handlers.syncNow=()=>tell('No live server. Commercial requests remain pending in this study.');
$('#scenario').onchange=e=>fixture(e.target.value);
fixture('online');
start('payment');
