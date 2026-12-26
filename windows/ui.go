package main

const indexHTML = `<!DOCTYPE html>
<html lang="en"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>Nova Share</title>
<style>
*{box-sizing:border-box;font-family:Segoe UI,system-ui,sans-serif}
body{margin:0;background:#EDEAF8;color:#1B1440}
.app{display:grid;grid-template-columns:230px 1fr 300px;min-height:100vh}
@media(max-width:1000px){.app{grid-template-columns:1fr}.side{display:none}}
.side{background:#17103A;color:#fff;padding:30px 24px}
.side h1{font-size:24px;margin:0 0 34px}
.nav{display:block;width:100%;text-align:left;border:0;background:transparent;color:#CFC9EA;
 padding:15px 18px;border-radius:16px;font-size:16px;margin:6px 0;cursor:pointer}
.nav.active{background:#FF5A76;color:#fff;font-weight:700}
main{padding:34px;background:#F7F5FD}
main h2{font-size:30px;margin:0}main .sub{color:#7A7396;margin:8px 0 24px}
.cards{display:grid;grid-template-columns:1fr 1fr;gap:18px}
@media(max-width:700px){.cards{grid-template-columns:1fr}}
.card{border-radius:30px;padding:26px;color:#fff;min-height:170px;position:relative;cursor:pointer}
.send{background:linear-gradient(135deg,#FF5A76,#FF9A5A)}
.recv{background:linear-gradient(135deg,#4A3AFF,#2EA6FF)}
.card h3{font-size:32px;margin:0 0 8px}.card p{margin:0;opacity:.94}
.arrow{position:absolute;right:28px;bottom:18px;font-size:54px;font-weight:800}
.drop{border:2px dashed #5B3DF5;border-radius:26px;padding:34px;text-align:center;margin:22px 0;background:#fff}
.drop b{font-size:24px}.drop p{color:#7A7396}
button{border:0;border-radius:999px;padding:13px 22px;font-weight:700;font-size:15px;cursor:pointer;background:#FF5A76;color:#fff}
button:hover{filter:brightness(1.06)}
input[type=text]{width:100%;padding:13px 16px;border-radius:999px;border:1px solid #DDD6F3;font-size:15px;margin:10px 0}
aside{padding:34px 24px;background:#EDEAF8}
aside h3{margin-top:0}
.device,.transfer{background:#fff;border-radius:22px;padding:15px;margin:12px 0;display:flex;gap:14px;align-items:center;cursor:pointer;box-shadow:0 6px 18px rgba(27,20,64,.06)}
.avatar,.chip{width:54px;height:54px;border-radius:16px;color:#fff;display:flex;align-items:center;justify-content:center;font-weight:800;flex:none}
.device small,.transfer small{color:#7A7396;display:block;margin-top:3px}
.grow{flex:1}.bar{height:9px;background:#EDEAF8;border-radius:999px;overflow:hidden;margin-top:9px}
.fill{height:100%;width:0;background:#7EDDBB;transition:width .25s}
.tick{width:30px;height:30px;border-radius:50%;background:#22C58B;color:#fff;display:flex;align-items:center;justify-content:center;font-weight:800}
.status{background:#fff;border-radius:22px;padding:18px;margin-top:18px}
</style></head><body>
<div class="app">
<nav class="side"><h1>✦ Nova Share</h1>
<button class="nav active">Home</button>
<button class="nav" onclick="document.getElementById('files').click()">Send</button>
<button class="nav" onclick="alert('This PC is ready to receive. On the phone, tap Send and choose this PC.')">Receive</button>
<button class="nav" onclick="document.getElementById('transfers').scrollIntoView()">History</button>
<button class="nav" onclick="alert('Received files are saved in Downloads/NovaShare')">Settings</button>
</nav>
<main>
<h2>Good to see you</h2><p class="sub" id="me">This PC is visible</p>
<div class="cards">
<section class="card send" onclick="document.getElementById('files').click()">
<h3>Send</h3><p>Choose files or folders</p><div class="arrow">↑</div></section>
<section class="card recv" onclick="alert('This PC is ready to receive. On the phone, tap Send and choose this PC.')">
<h3>Receive</h3><p>Let others find you</p><div class="arrow">↓</div></section>
</div>
<div class="drop" id="drop"><b>Drop files here</b><p>or click to browse</p>
<input type="file" id="files" multiple></div>
<input type="text" id="ip" placeholder="Receiver IP, e.g. 192.168.1.5 (or tap a nearby device)">
<button onclick="send()">Send Files</button>
<div class="status"><b id="msg">Ready to receive</b><div id="file"></div>
<div class="bar"><div class="fill" id="fill"></div></div></div>
<h3 id="transfers" style="margin-top:28px">Transfers</h3>
<div id="received"></div>
<p><small style="color:#7A7396">Both devices must be on the same Wi-Fi, or connect one device to the other's hotspot. Works with the Nova Share Android app.</small></p>
</main>
<aside><h3>Nearby devices</h3>
<button onclick="search()">Search Devices</button>
<div id="devices"><p style="color:#7A7396">Open Receive on the other device, then search.</p></div>
</aside>
</div>
<script>
let dropped=[];
const drop=document.getElementById('drop');
drop.ondragover=e=>e.preventDefault();
drop.ondrop=e=>{e.preventDefault();dropped=[...e.dataTransfer.files];
 drop.querySelector('b').textContent=dropped.length+' file(s) ready to send';};
const colors=['#5B3DF5','#22C58B','#FF9A5A','#2EA6FF'];
async function search(){
 const box=document.getElementById('devices');box.innerHTML='<p>Searching...</p>';
 const devices=await (await fetch('/api/discover')).json();
 box.innerHTML=devices.length?'':'<p style="color:#7A7396">No device found. Open Receive on the other device, then search again.</p>';
 devices.forEach((d,i)=>{
  const el=document.createElement('div');el.className='device';
  const initials=d.name.slice(0,2).toUpperCase();
  el.innerHTML='<div class="avatar" style="background:'+colors[i%4]+'">'+initials+'</div>'+
   '<div class="grow"><b>'+d.name+'</b><small>'+d.platform+' • '+d.ip+'</small></div><div class="tick">✓</div>';
  el.onclick=()=>{document.getElementById('ip').value=d.ip;send();};
  box.appendChild(el);
 });
}
async function send(){
 const ip=document.getElementById('ip').value.trim();
 const picked=[...document.getElementById('files').files];
 const files=dropped.length?dropped:picked;
 if(!files.length){alert('Choose files first.');return;}
 if(!ip){alert('Search and tap a nearby device, or enter its IP.');return;}
 const form=new FormData();form.append('ip',ip);
 files.forEach(f=>form.append('files',f));
 await fetch('/api/send',{method:'POST',body:form});
}
function chipColor(name){
 const ext=(name.split('.').pop()||'').toUpperCase();
 if(ext==='MP4'||ext==='MOV')return '#5B3DF5';
 if(ext==='PDF')return '#22C58B';
 if(ext==='APK')return '#2EA6FF';
 if(ext==='MP3')return '#FF9A5A';
 return '#FF5A76';
}
async function poll(){
 try{
  const s=await (await fetch('/api/status')).json();
  document.getElementById('msg').textContent=s.message;
  document.getElementById('file').textContent=s.file?(s.file+' • '+s.percent+'%'):'';
  document.getElementById('fill').style.width=s.percent+'%';
  document.getElementById('me').textContent='This PC is visible as '+s.name+' • IP: '+s.ip;
  document.getElementById('received').innerHTML=(s.received||[]).map(f=>{
   const ext=(f.split('.').pop()||'FILE').toUpperCase().slice(0,4);
   return '<div class="transfer" style="cursor:pointer" title="Open in file manager" onclick="fetch(\'/api/open?name=\'+encodeURIComponent(\''+f+'\'))"><div class="chip" style="background:'+chipColor(f)+'">'+ext+'</div>'+
    '<div class="grow"><b>'+f+'</b><small>Received • Downloads/NovaShare • click to open</small></div><div class="tick">✓</div></div>';
  }).join('')||'<p style="color:#7A7396">No transfers yet</p>';
 }catch(e){}
 setTimeout(poll,700);
}
poll();
</script></body></html>`
