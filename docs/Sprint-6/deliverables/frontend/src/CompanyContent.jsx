import React,{useState} from 'react';
import {request} from './requests.js';
export default function CompanyContent({id}){
 const [rows,setRows]=useState(null),[error,setError]=useState(''),[busy,setBusy]=useState(false);
 async function open(){setBusy(true);setError('');try{setRows(await request('/final/company-content/'+id));}catch(e){setError(e.message);}finally{setBusy(false);}}
 return <div style={{marginTop:16}}><button disabled={busy} onClick={open}>View company posts and verified work</button>{error&&<p role="alert">{error}</p>}{rows&&<><button onClick={()=>setRows(null)}>Close</button>{!rows.length&&<p>No company posts or selected showcases yet.</p>}{rows.map(p=><article className="final-card" key={p.id} style={{marginTop:16}}><h3>{p.title}</h3>{p.media_url&&(p.media_type==='VIDEO'?<video src={p.media_url} controls preload="metadata" style={{width:'100%',maxHeight:420}}/>:<img src={p.media_url} alt={p.title} loading="lazy" style={{width:'100%',maxHeight:420,objectFit:'contain'}}/>)}<p>{p.description}</p>{p.verification_status==='APPROVED'&&<strong>Verified student collaboration</strong>}</article>)}</>}</div>;
}
