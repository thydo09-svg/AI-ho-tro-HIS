const crypto=require('node:crypto');
const fields=['S','O','A','P','uncertainties'];
const hash=s=>crypto.createHash('sha256').update(s).digest();
module.exports=async(req,res)=>{
 res.setHeader('Cache-Control','no-store');
 try {
 const keys=JSON.parse(process.env.MTG_DOCTOR_TOKENS||'{}');
 const auth=String(req.headers.authorization||'');
 const doctor=Object.keys(keys).find(k=>/^BS00[1-6]$/.test(k)&&typeof keys[k]==='string'&&keys[k].length>=32&&crypto.timingSafeEqual(hash(auth),hash('Bearer '+keys[k])));
 if(!doctor)return res.status(401).json({error:'Unauthorized'});
 const url=process.env.SUPABASE_URL,key=process.env.SUPABASE_SERVICE_ROLE_KEY;
 if(!url||!key||!/^https:\/\/[a-z0-9-]+\.supabase\.co\/?$/.test(url))return res.status(503).json({error:'Configure database'});
 const base=url.replace(/\/$/,'')+'/rest/v1/mtg_test_drafts';
 const cutoff=new Date(Date.now()-172800000).toISOString();
 const scope='doctor=eq.'+doctor+'&created_at=gt.'+encodeURIComponent(cutoff);
 const call=async(query,method='GET',body)=>{const r=await fetch(base+'?'+query,{method,headers:{apikey:key,Authorization:'Bearer '+key,'Content-Type':'application/json',Prefer:'return=representation'},body:body===undefined?undefined:JSON.stringify(body),signal:AbortSignal.timeout(10000)});if(!r.ok){const e=Error('Database HTTP '+r.status);e.status=r.status;throw e;}return r.json();};
 if(req.method==='GET')return res.json({doctor,rows:await call(scope+'&order=slot.desc&limit=200')});
 if(req.method!=='POST')return res.status(405).json({error:'POST required'});
 const b=typeof req.body==='string'?JSON.parse(req.body):req.body;
 if(b?.synthetic!==true||typeof b.visit_id!=='string'||!/^[a-zA-Z0-9_-]{1,100}$/.test(b.visit_id)||!Number.isSafeInteger(b.slot)||Math.abs(Date.now()-b.slot)>172800000||typeof b.raw!=='string'||b.raw.length>8000||!fields.every(k=>typeof b.soap?.[k]==='string'&&b.soap[k].length<=12000))return res.status(400).json({error:'Invalid synthetic draft'});
 const row={doctor,visit_id:b.visit_id,slot:b.slot,raw:b.raw,soap:Object.fromEntries(fields.map(k=>[k,b.soap[k]])),reviewed:b.reviewed===true};
 let rows;
 if(b.revision===0) rows=await call('','POST',{...row,revision:1});
 else if(Number.isSafeInteger(b.revision)&&b.revision>0)rows=await call(scope+'&visit_id=eq.'+encodeURIComponent(b.visit_id)+'&revision=eq.'+b.revision,'PATCH',{...row,revision:b.revision+1});
 else return res.status(400).json({error:'Invalid revision'});
 if(!rows.length)return res.status(409).json({error:'Draft changed or expired; refresh'});
 return res.json({doctor,row:rows[0]});
 }catch(e){return res.status(e.status===409?409:502).json({error:e.status===409?'Draft exists; refresh before editing':'Database request failed'});}
};
