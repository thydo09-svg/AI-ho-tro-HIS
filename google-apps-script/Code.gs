/** Medical Time Guard v3 - complete Apps Script backend.
 * Paste this entire file into Code.gs. Preserve existing Script Properties.
 * TEST ONLY. Create a NEW spreadsheet and NEW bound script. Never paste into production.
 */
const MTG_SPREADSHEET_ID = 'DIEN_ID_SHEET_TEST';
const MTG_PRODUCTION_ID = '1U09EaC6T4h0viot9QGdx06Dn64v3g6K9B6a50HtsnS0';
function getMTGSpreadsheet_() {
  const id = String(MTG_SPREADSHEET_ID || '').trim();
  if (!id || id === 'DIEN_ID_SHEET_TEST' || id === MTG_PRODUCTION_ID) throw new Error('TEST_SHEET_REQUIRED');
  return SpreadsheetApp.openById(id);
}

/** MTG v2. Bound Apps Script. One device/account, one tab/account. No patient identifiers. */
const MTG_V2_HEADERS=['Ngày','Khung giờ','Khám','Thủ thuật','CLS','Bác sĩ','KTV','Máy','Trạng thái'];
const MTG_V2_KINDS=['CONSULTATION','PROCEDURE','CLS_READING'];
const MTG_V2_STEP=300000;
const MTG_V2_TZ='Asia/Ho_Chi_Minh';
function setupSixUsersV2(){
  const lock=LockService.getScriptLock(); lock.waitLock(20000);
  try {
    const ss=getMTGSpreadsheet_(); if(!ss) throw Error('Hãy mở Apps Script từ Google Sheets');
    const p=PropertiesService.getScriptProperties();
    for(let i=1;i<=6;i++){
      const id='BS'+String(i).padStart(3,'0'), prop='MTG_V2_'+id;
      let sh=ss.getSheetByName(id); if(!sh) sh=ss.insertSheet(id);
      sh.getRange(1,1,1,9).setValues([MTG_V2_HEADERS]).setFontWeight('bold').setBackground('#F8D7E8'); sh.setFrozenRows(1);
      if(!p.getProperty(prop)) p.setProperty(prop,JSON.stringify({tab:id,key:Utilities.getUuid().replace(/-/g,'')+Utilities.getUuid().replace(/-/g,''),device:'',lastSeq:0,lastDigest:''}));
      console.log(id+': '+(p.getProperty(prop)?'sẵn sàng':'lỗi'));
    }
  } finally {lock.releaseLock();}
}
function checkUsersV2(){
 const p=PropertiesService.getScriptProperties();
 for(let i=1;i<=6;i++){const id='BS'+String(i).padStart(3,'0'),raw=p.getProperty('MTG_V2_'+id);if(!raw){console.log(id+': chưa có');continue;}const a=JSON.parse(raw);console.log(JSON.stringify({id,tab:a.tab,keyLength:String(a.key||'').length,deviceBound:!!a.device,lastSeq:a.lastSeq||0}));}
}
function doGet(){return jsonV2_({ok:true,service:'MTG_HYBRID_TEST',version:3,patch:'0.2',protocol:2});}
function doPost(e){
 const lock=LockService.getScriptLock();
 try {
  const raw=e&&e.postData&&e.postData.contents;
  
if (!raw || raw.length > 900000) {
  console.error(JSON.stringify({
    event: 'PAYLOAD_DIAGNOSTIC',
    hasEvent: !!e,
    hasPostData: !!(e && e.postData),
    contentLength: raw ? raw.length : 0,
    contentType: e && e.postData
      ? e.postData.type
      : null,
    parameterNames: e && e.parameter
      ? Object.keys(e.parameter)
      : [],
    at: new Date().toISOString()
  }));

  throw Error('PAYLOAD_INVALID');
}

  const b=JSON.parse(raw),id=String(b.userId||'');
   if(b.environment!=='MTG_HYBRID_TEST') throw Error('TEST_ONLY');
   getMTGSpreadsheet_();
  if(!/^BS00[1-6]$/.test(id)) throw Error('UNAUTHORIZED');
  lock.waitLock(20000);
  
if (b.action === 'activate') {
  console.log(JSON.stringify({
    event: 'ACTIVATION_RECEIVED',
    userId: id,
    hasDeviceId: !!b.deviceId,
    hasCode: !!b.code,
    codeLength: String(b.code || '').length,
    at: new Date().toISOString()
  }));

  const response = activateDeviceV2_(b);

  console.log(JSON.stringify({
    event: 'ACTIVATION_PROCESSED',
    userId: id,
    at: new Date().toISOString()
  }));

  return response;
}

  const p=PropertiesService.getScriptProperties(),prop='MTG_V2_'+id,rawAccount=p.getProperty(prop);
  if(!rawAccount) throw Error('UNAUTHORIZED');
  const a=JSON.parse(rawAccount);
  if(!b.key||b.key!==a.key) throw Error('UNAUTHORIZED');
  if(a.enabled===false) throw Error('ACCOUNT_DISABLED');
  if(!/^[0-9a-f-]{36}$/.test(String(b.deviceId||''))) throw Error('DEVICE_INVALID');
  if(!a.device) throw Error('DEVICE_NOT_ACTIVATED');
  if(a.device!==b.deviceId) throw Error('DEVICE_MISMATCH');
  if(b.action==='statusV3') return jsonV2_({ok:true,action:'statusV3',userId:id,deviceBound:true,serverSeq:a.lastSeq||0,enabled:a.enabled!==false});
  if(b.action==='adminV3') return adminV3_(b,a,p);
  const sheet02=getMTGSpreadsheet_().getSheetByName(a.tab); if(!sheet02) throw Error('TAB_MISSING');
  if(b.action==='pull02') return jsonV2_({ok:true,manual:manual02_(sheet02),seq:a.lastSeq||0});
  if(b.action!=='commit02') throw Error('UPDATE_APK_REQUIRED');
  if(!Number.isSafeInteger(b.seq)||b.seq<1) throw Error('SEQ_INVALID');
  if(!Array.isArray(b.records)||b.records.length>3000) throw Error('RECORDS_INVALID');
  const digest=Utilities.computeDigest(Utilities.DigestAlgorithm.SHA_256,JSON.stringify(b.records)).map(x=>('0'+(x&255).toString(16)).slice(-2)).join('');
  // Idempotent retry only when the exact payload was already committed.
  if(b.seq <= (a.lastSeq||0)){
    if(b.seq===(a.lastSeq||0)&&digest===a.lastDigest) return jsonV2_({ok:true,duplicate:true,userId:id,seq:a.lastSeq,manual:manual02_(sheet02)});
    return jsonV2_({ok:false,error:'SEQ_CONFLICT',serverSeq:a.lastSeq});
  }
  const slots=new Map();
   const cutoff=Date.now()-172800000;
  for(const r of b.records){
    if(!r||!MTG_V2_KINDS.includes(r.kind)||Object.keys(r).some(k=>!['kind','start','end'].includes(k))) throw Error('RECORD_INVALID');
    if(!Number.isSafeInteger(r.start)||!Number.isSafeInteger(r.end)||r.start<=0||r.end<=r.start||r.end-r.start>86400000) throw Error('TIME_INVALID');
    if(r.end<=cutoff) continue;
     const label=r.kind==='CONSULTATION'?'Khám':r.kind==='PROCEDURE'?'Thủ thuật':'Đọc CLS';
    const entry=label+' '+fmtV2_(r.start,'HH:mm')+'–'+fmtV2_(r.end,'HH:mm');
    for(let t=Math.floor(r.start/MTG_V2_STEP)*MTG_V2_STEP;t<r.end;t+=MTG_V2_STEP){
       if(t+MTG_V2_STEP<=cutoff) continue;
      const day=fmtV2_(t,'yyyy-MM-dd'),time=fmtV2_(t,'HH:mm'),k=day+'|'+time;
      if(!slots.has(k)) slots.set(k,{day,time,exam:[],proc:[],cls:[]});
      const s=slots.get(k);(r.kind==='CONSULTATION'?s.exam:r.kind==='PROCEDURE'?s.proc:s.cls).push(entry);
    }
  }
  const rows=[...slots.values()].sort((x,y)=>x.day.localeCompare(y.day)||x.time.localeCompare(y.time)).map(s=>[s.day,s.time,s.exam.join('\n'),s.proc.join('\n'),s.cls.join('\n'),'','','','ANDROID_SYNC']);
  const sh=getMTGSpreadsheet_().getSheetByName(a.tab);if(!sh) throw Error('TAB_MISSING');
  const manual=manual02_(sh);
  const gap=Math.max(0,Math.min(3600000,Number(b.gap)||0));
  for(const r of b.records) if(r.end>cutoff) for(const m of manual) {
    if(r.start<m.end+gap && r.end>m.start-gap) return jsonV2_({ok:false,error:'SHEET_CONFLICT '+fmtV2_(m.start,'dd/MM HH:mm'),manual});
  }
  replaceAppRowsTest_(sh, rows);
  SpreadsheetApp.flush();
  a.device=b.deviceId;a.lastSeq=b.seq;a.lastDigest=digest;p.setProperty(prop,JSON.stringify(a));
  try{refreshViewsV3_();}catch(e){console.error(String(e));}
  return jsonV2_({ok:true,userId:id,seq:b.seq,slots:rows.length,manual});
 } catch (err) {
  const error = String(err.message || err);

  console.error(JSON.stringify({
    event: 'MTG_API_ERROR',
    error: error,
    at: new Date().toISOString()
  }));

  return jsonV2_({
    ok: false,
    error: error
  });
} finally {
  if (lock.hasLock()) lock.releaseLock();
}

}
function fmtV2_(ms,format){return Utilities.formatDate(new Date(ms),MTG_V2_TZ,format);}
function jsonV2_(o){return ContentService.createTextOutput(JSON.stringify(o)).setMimeType(ContentService.MimeType.JSON);}


/** Bootstrap BS001 only, executed manually by the Apps Script project owner.
 * Never depends on ACTIVATION_USER_ID. For routine BS002..BS006 use Android BS001.
 * Do not run when BS001 already has a bound device.
 */
function bootstrapAdminBS001V3(){
 const lock=LockService.getScriptLock();lock.waitLock(20000);
 try{
  const p=PropertiesService.getScriptProperties();
  const raw=p.getProperty('MTG_V2_BS001');
  if(!raw)throw Error('Run setupSixUsersV2 first');
  const a=JSON.parse(raw);
  if(a.device)throw Error('BS001 already bound. Bootstrap cannot replace an active admin device.');
  const code=issueCodeForV3_('BS001',p);
  console.log('BS001 bootstrap activation code: '+code+' (valid 5 minutes, one use)');
 }finally{lock.releaseLock();}
}
function issueCodeForV3_(id,p){
 if(!/^BS00[1-6]$/.test(id))throw Error('TARGET_INVALID');
 const code=v3Code_(),salt=Utilities.getUuid();
 p.setProperty('MTG_ACTIVATION_'+id,JSON.stringify({digest:hashActivationV2_(id,code,salt),salt,expires:Date.now()+300000,attempts:0}));
 return code;
}
function hashActivationV2_(id,code,salt){
 const bytes=Utilities.computeDigest(Utilities.DigestAlgorithm.SHA_256,id+'|'+code+'|'+salt);
 return bytes.map(x=>('0'+(x&255).toString(16)).slice(-2)).join('');
}
function activateDeviceV2_(b){
 const p=PropertiesService.getScriptProperties(),id=String(b.userId||'');
 if(!/^[0-9a-f-]{36}$/.test(String(b.deviceId||''))) throw Error('DEVICE_INVALID');
 if(!/^\d{6}$/.test(String(b.code||''))) throw Error('CODE_INVALID');
 const key='MTG_ACTIVATION_'+id,raw=p.getProperty(key);
 if(!raw) throw Error('CODE_MISSING');
 const token=JSON.parse(raw);
 if(Date.now()>token.expires){p.deleteProperty(key);throw Error('CODE_EXPIRED');}
 if(token.attempts>=5){p.deleteProperty(key);throw Error('CODE_LOCKED');}
 token.attempts++;p.setProperty(key,JSON.stringify(token));
 if(hashActivationV2_(id,String(b.code),token.salt)!==token.digest){
   if(token.attempts>=5)p.deleteProperty(key);
   throw Error('CODE_WRONG');
 }
 const property='MTG_V2_'+id,a=JSON.parse(p.getProperty(property)||'null');
 if(!a||a.enabled===false) throw Error('ACCOUNT_DISABLED');
 // Validate spreadsheet before consuming activation token.
 const changed=!!a.device && a.device!==b.deviceId;
 const sheet=getMTGSpreadsheet_().getSheetByName(a.tab);
 if (!sheet) throw Error('TAB_MISSING');
 const hasSheetData=sheet.getLastRow()>1;
 a.device=b.deviceId;
 // Rotate the long-lived secret so the old phone cannot authenticate again.
 a.key=Utilities.getUuid().replace(/-/g,'')+Utilities.getUuid().replace(/-/g,'');
 p.setProperty(property,JSON.stringify(a));
 // Consume only after device binding has been saved successfully.
 p.deleteProperty(key);
 return jsonV2_({ok:true,action:'activated',userId:id,key:a.key,serverSeq:a.lastSeq||0,
    requiresReview:(a.lastSeq||0)>0||hasSheetData,deviceReplaced:changed});
}

/** MTG v3. The spreadsheet is the server-side source for the 24h visualizations.
 * Never deletes BS001..BS006 rows, and never uses a device-supplied admin identity.
 */
const MTG_V3_COLORS={CONSULTATION:'#D8EAFD',CLS_READING:'#E6D9FA',PROCEDURE:'#FAD9E3'};
function onOpen(){SpreadsheetApp.getUi().createMenu('Medical Time Guard v3')
 .addItem('Làm mới lịch 24 giờ','refreshViewsV3_')
 .addItem('Hướng dẫn quản trị BS001','showAdminHelpV3_').addToUi();}
function showAdminHelpV3_(){SpreadsheetApp.getUi().alert('Quản trị thiết bị từ ứng dụng Android đã kích hoạt BS001 → Quản trị v3. Menu Sheets không tự cấp quyền quản trị cho người đang mở bảng.');}
function v3Code_(){let n;do{n=parseInt(Utilities.getUuid().replace(/-/g,'').slice(0,8),16);}while(n>=4294000000);return String(n%1000000).padStart(6,'0');}
function adminV3_(b,admin,p){
 if(b.userId!=='BS001'||!admin.device||admin.device!==b.deviceId) throw Error('ADMIN_DENIED');
 const target=String(b.target||'');if(!/^BS00[1-6]$/.test(target))throw Error('TARGET_INVALID');
 const op=String(b.operation||'');if(!['status','revoke','replace','issue'].includes(op))throw Error('OP_INVALID');
 const prop='MTG_V2_'+target,raw=p.getProperty(prop);if(!raw)throw Error('ACCOUNT_MISSING');
 const account=JSON.parse(raw);
 if(op==='status')return jsonV2_({ok:true,target:target,deviceBound:!!account.device,lastSeq:account.lastSeq||0,enabled:account.enabled!==false});
 if(target==='BS001'&&op!=='status')throw Error('ADMIN_SELF_MANAGEMENT_DISABLED');
 // Confirmed by UI, but also require explicit acknowledgement in the signed admin request.
 if(b.confirm!==true)throw Error('CONFIRM_REQUIRED');
 let code='';
 if(op==='revoke'||op==='replace'){
   account.device='';account.key=Utilities.getUuid().replace(/-/g,'')+Utilities.getUuid().replace(/-/g,'');
   p.setProperty(prop,JSON.stringify(account));p.deleteProperty('MTG_ACTIVATION_'+target);
 }
 if(op==='issue'||op==='replace'){
   code=issueCodeForV3_(target,p);
 }
 auditV3_('BS001',op,target, b.deviceId);
 return jsonV2_({ok:true,target:target,operation:op,code:code,expiresInSeconds:code?300:0});
}
function auditV3_(actor,action,target,deviceId){
 const ss=getMTGSpreadsheet_();let sh=ss.getSheetByName('MTG_ADMIN_AUDIT');
 if(!sh){sh=ss.insertSheet('MTG_ADMIN_AUDIT');sh.appendRow(['Thời điểm','Quản trị viên','Hành động','Tài khoản','Thiết bị quản trị']);}
 sh.appendRow([new Date(),actor,action,target,String(deviceId||'')]);
}
function refreshViewsV3_(){
 const ss=getMTGSpreadsheet_(),tz=MTG_V2_TZ;
 const now=new Date(),date=Utilities.formatDate(now,tz,'yyyy-MM-dd');
 const start=new Date(date+'T07:00:00+07:00').getTime();
 const from=now.getTime()<start?start-86400000:start;
 const to=from+86400000;
 const docs=['BS001','BS002','BS003','BS004','BS005','BS006'];
 const matrix=Array.from({length:288},(_,i)=>Array.from({length:6},()=>[]));
 const details=[];
 docs.forEach((id,col)=>{
  const sh=ss.getSheetByName(id);if(!sh||sh.getLastRow()<2)return;
  const rows=read02_(sh);
  rows.forEach(x=>{
   const r=x.r,dateText=x.day,hm=x.time;
   if(!/^\d{4}-\d{2}-\d{2}$/.test(dateText)||!/^\d{2}:\d{2}$/.test(hm))return;
   const t=new Date(dateText+'T'+hm+':00+07:00').getTime();
   if(t<from||t>=to)return;
   const index=Math.floor((t-from)/300000);
   [['CONSULTATION',r[2]],['PROCEDURE',r[3]],['CLS_READING',r[4]]].forEach(pair=>{
    if(!pair[1])return;
    matrix[index][col].push(pair[0]);
    details.push([new Date(t),id,pair[0],pair[1]]);
   });
  });
 });
 let summary=ss.getSheetByName('LICH_24H');if(!summary)summary=ss.insertSheet('LICH_24H');
 summary.clear();summary.getRange(1,1,1,7).setValues([['Khung giờ',...docs]]);
 const values=matrix.map((row,i)=>[new Date(from+i*300000),...row.map(x=>[...new Set(x)].map(k=>k==='CONSULTATION'?'Khám':k==='PROCEDURE'?'Thủ thuật':'Đọc CLS').join(' + '))]);
 summary.getRange(2,1,288,7).setValues(values);summary.getRange(2,1,288,1).setNumberFormat('dd/MM HH:mm');
 summary.setFrozenRows(1);summary.getRange(1,1,1,7).setFontWeight('bold').setBackground('#F8D7E8');
 const backgrounds=matrix.map(row=>row.map(types=>types.length===0?'#FFFFFF':types.length>1?'#FCE8B2':MTG_V3_COLORS[types[0]]));
 summary.getRange(2,2,288,6).setBackgrounds(backgrounds);summary.autoResizeColumns(1,7);
 let detail=ss.getSheetByName('LICH_CHI_TIET');if(!detail)detail=ss.insertSheet('LICH_CHI_TIET');
 detail.clear();detail.getRange(1,1,1,4).setValues([['Khung giờ','Bác sĩ','Loại','Chi tiết']]);
 if(details.length){detail.getRange(2,1,details.length,4).setValues(details);detail.getRange(2,1,details.length,1).setNumberFormat('dd/MM HH:mm');
 detail.getRange(2,3,details.length,1).setBackgrounds(details.map(x=>[MTG_V3_COLORS[x[2]]]));}
 detail.getRange(1,1,1,4).setFontWeight('bold').setBackground('#F8D7E8');detail.setFrozenRows(1);
 return {from:new Date(from).toISOString(),to:new Date(to).toISOString(),slots:288,activities:details.length};
}

/** Safe server diagnostics. Does not disclose keys, device IDs or patient data.
 * Run in Apps Script editor. No records are changed.
 */
function diagnoseMTGV3(){
 const p=PropertiesService.getScriptProperties();
 const ss=getMTGSpreadsheet_();
 if(!ss) throw Error('SPREADSHEET_UNAVAILABLE');
 const report={spreadsheetAccessible:true,users:[]};
 for(let i=1;i<=6;i++){
  const id='BS'+String(i).padStart(3,'0');
  const raw=p.getProperty('MTG_V2_'+id);
  if(!raw){report.users.push({id,error:'ACCOUNT_MISSING'});continue;}
  try{
   const a=JSON.parse(raw),sh=ss.getSheetByName(a.tab);
   report.users.push({id,tabExists:!!sh,deviceBound:!!a.device,
    keyValid:typeof a.key==='string'&&a.key.length===64,
    lastSeq:a.lastSeq||0,rows:sh?sh.getLastRow():null});
  }catch(e){report.users.push({id,error:'ACCOUNT_JSON_INVALID'});}
 }
 console.log(JSON.stringify(report,null,2));
 return report;
}

function checkBS001ActivationV3() {
  const p = PropertiesService.getScriptProperties();
  const raw = p.getProperty('MTG_V2_BS001');

  if (!raw) {
    console.log('ACCOUNT_MISSING');
    return;
  }

  const a = JSON.parse(raw);
  const tokenRaw = p.getProperty('MTG_ACTIVATION_BS001');
  const token = tokenRaw ? JSON.parse(tokenRaw) : null;

  const result = {
    userId: 'BS001',
    deviceBound: !!a.device,
    keyConfigured: typeof a.key === 'string' &&
                   a.key.length === 64,
    activationCodePending: !!token,
    activationCodeExpired: token
      ? Date.now() > token.expires
      : null,
    activationAttempts: token ? token.attempts : null,
    lastSeq: a.lastSeq || 0
  };

  console.log(JSON.stringify(result, null, 2));
  return result;
}

// Run once in the NEW test Apps Script project only.
function installCleanupTest(){getMTGSpreadsheet_(); if(!ScriptApp.getProjectTriggers().some(t=>t.getHandlerFunction()==='cleanupTest')) ScriptApp.newTrigger('cleanupTest').timeBased().everyHours(1).create();}
function cleanupTest(){const lock=LockService.getScriptLock();lock.waitLock(20000);try{const ss=getMTGSpreadsheet_(),cutoff=Date.now()-172800000;for(let i=1;i<=6;i++){const sh=ss.getSheetByName('BS00'+i);if(!sh)continue;const rows=read02_(sh);for(let j=rows.length-1;j>=0;j--){const x=rows[j];const ms=Date.parse(x.day+'T'+x.time+':00+07:00');if(Number.isFinite(ms)&&ms+300000<=cutoff)sh.deleteRow(x.row);}}refreshViewsV3_();}finally{lock.releaseLock();}}

// Column J contains a fingerprint of the exact Android-generated row. Any edit makes it manual.
function signature02_(r){return Utilities.base64EncodeWebSafe(Utilities.computeDigest(Utilities.DigestAlgorithm.SHA_256,JSON.stringify(r.slice(0,9).map(String))));}
function owned02_(r){return r[9] === 'MTG02:'+signature02_(r);}
function time02_(raw,display,tz,isDate){
 if(raw instanceof Date) return Utilities.formatDate(raw,tz,isDate?'yyyy-MM-dd':'HH:mm');
 const x=String(display||'').trim();
 if(isDate){const m=x.match(/^(\d{1,2})[\/.-](\d{1,2})[\/.-](\d{4})$/);return m?m[3]+'-'+m[2].padStart(2,'0')+'-'+m[1].padStart(2,'0'):x;}
 const m=x.match(/^(\d{1,2}):(\d{2})(?::\d{2})?$/);return m?m[1].padStart(2,'0')+':'+m[2]:x;
}
function read02_(sh){const n=sh.getLastRow()-1;if(n<=0)return [];const rg=sh.getRange(2,1,n,10),raw=rg.getValues(),disp=rg.getDisplayValues(),tz=sh.getParent().getSpreadsheetTimeZone();return disp.map((r,i)=>({r,day:time02_(raw[i][0],r[0],tz,true),time:time02_(raw[i][1],r[1],tz,false),row:i+2}));}
function manual02_(sh){const out=[],cutoff=Date.now()-172800000;for(const x of read02_(sh)){const r=x.r;if(owned02_(r)||!r.slice(0,9).some(Boolean))continue;
 if(!/^\d{4}-\d{2}-\d{2}$/.test(x.day)||!/^\d{2}:\d{2}$/.test(x.time))throw Error('INVALID_MANUAL_ROW '+x.row);
 const start=Date.parse(x.day+'T'+x.time+':00+07:00');if(!Number.isFinite(start))throw Error('INVALID_MANUAL_ROW '+x.row);
 if(start+300000<=cutoff)continue;
 out.push({id:'sheet:'+x.day+'T'+x.time,kind:r[3]?'PROCEDURE':r[4]?'CLS_READING':'CONSULTATION',start,end:start+300000});
 }return out;}
function replaceAppRowsTest_(sh,rows){
 sh.getRange(1,10).setValue('MTG ownership (do not edit)');
 const old=read02_(sh);for(let i=old.length-1;i>=0;i--)if(owned02_(old[i].r))sh.deleteRow(old[i].row);
 if(!rows.length)return;const start=sh.getLastRow()+1,required=start+rows.length-1;if(sh.getMaxRows()<required)sh.insertRowsAfter(sh.getMaxRows(),required-sh.getMaxRows());
 sh.getRange(start,1,rows.length,10).setNumberFormat('@');sh.getRange(start,1,rows.length,10).setValues(rows.map(r=>r.concat('MTG02:'+signature02_(r))));
}
