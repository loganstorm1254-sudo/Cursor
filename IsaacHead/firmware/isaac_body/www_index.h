#pragma once
// Compact phone face served at SoftAP http://192.168.4.1/
static const char INDEX_HTML[] PROGMEM = R"HTML(
<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="utf-8"/>
<meta name="viewport" content="width=device-width,initial-scale=1,viewport-fit=cover"/>
<meta name="apple-mobile-web-app-capable" content="yes"/>
<title>Isaac</title>
<style>
:root{--bg:#0e1012;--dome:#2a2e32;--hi:#3a4046;--a:#7ad7ff;--b:#00a8e8;--c:#0077b6;--g:#00b4ff}
*{box-sizing:border-box}html,body{margin:0;height:100%;background:var(--bg);color:#9aa3ad;font-family:system-ui,sans-serif;overflow:hidden;touch-action:none;user-select:none}
.face{position:fixed;inset:0;display:grid;place-items:center}
.dome{position:relative;width:min(92vw,72vh);height:min(110vw,88vh);border-radius:50% 50% 46% 46%/54% 54% 46% 46%;background:radial-gradient(120% 90% at 50% 18%,var(--hi),var(--dome) 55%,#1a1d20);box-shadow:inset 0 -30px 60px rgba(0,0,0,.45);transform:translate3d(var(--tx,0px),var(--ty,0px),0) rotateY(var(--ry,0deg)) rotateX(var(--rx,0deg))}
.seam{position:absolute;left:50%;top:8%;bottom:18%;width:1px;background:rgba(255,255,255,.06);transform:translateX(-50%)}
.eyes{position:absolute;left:0;right:0;top:38%;display:flex;justify-content:center;gap:clamp(1.5rem,10vw,4.5rem)}
.eye{width:clamp(4.5rem,18vw,7.5rem);height:clamp(4.5rem,18vw,7.5rem);border-radius:50%;background:radial-gradient(circle at 40% 35%,var(--a),var(--b) 55%,var(--c));box-shadow:0 0 36px 10px rgba(0,180,255,.55);animation:sh 4s ease-in-out infinite alternate}
@keyframes sh{from{opacity:1}to{opacity:.86}}
.hud{position:fixed;left:0;right:0;bottom:0;padding:.75rem 1rem calc(.75rem + env(safe-area-inset-bottom));background:linear-gradient(transparent,rgba(0,0,0,.85) 35%);display:flex;flex-direction:column;gap:.55rem;z-index:5}
.row{display:flex;gap:.5rem}.pad,.pill{flex:1;border:1px solid #333940;background:#1a1e22;color:#d7dde4;border-radius:12px;padding:.7rem .5rem;font:inherit}
.pill{flex:0;border-radius:999px;padding:.35rem .75rem;font-size:.8rem}.pill.off{color:#c45c5c}.pill.on{color:#6dcea1}
.hint{margin:0;font-size:.72rem;opacity:.75}
</style>
</head>
<body>
<div id="face" class="face"><div class="dome"><div class="seam"></div><div class="eyes"><div class="eye"></div><div class="eye"></div></div></div></div>
<aside class="hud">
<div class="row"><span id="link" class="pill off">ESP32 offline</span></div>
<div class="row">
<button class="pad" data-cmd="shake">Shake</button>
<button class="pad" data-cmd="center">Center</button>
<button class="pad" data-cmd="nod">Nod</button>
</div>
<p class="hint">Drag face to look. Motors on ESP32 · Wi‑Fi Isaac-Head</p>
</aside>
<script>
const link=document.getElementById('link'),face=document.getElementById('face'),dome=document.querySelector('.dome');
let ws,yaw=0,pitch=0,drag=false,last=0;
function set(ok,t){link.className='pill '+(ok?'on':'off');link.textContent=t}
function send(o){if(ws&&ws.readyState===1)ws.send(JSON.stringify(o))}
function paint(){dome.style.setProperty('--ry',(yaw*.35)+'deg');dome.style.setProperty('--rx',(-pitch*.35)+'deg');dome.style.setProperty('--tx',(yaw*.4)+'px');dome.style.setProperty('--ty',(-pitch*.35)+'px')}
function look(y,p,force){yaw=Math.max(-90,Math.min(90,y));pitch=Math.max(-45,Math.min(45,p));paint();const n=performance.now();if(force||n-last>40){last=n;send({t:'look',yaw:Math.round(yaw),pitch:Math.round(pitch)})}}
function connect(){set(false,'Connecting…');ws=new WebSocket('ws://'+location.hostname+':81/');ws.onopen=()=>set(true,'ESP32 linked');ws.onclose=()=>{set(false,'ESP32 offline');setTimeout(connect,2000)};ws.onerror=()=>set(false,'ESP32 error')}
face.onpointerdown=e=>{drag=true;face.setPointerCapture(e.pointerId);const r=face.getBoundingClientRect();look(((e.clientX-r.left)/r.width*2-1)*55,-((e.clientY-r.top)/r.height*2-1)*30)};
face.onpointermove=e=>{if(!drag)return;const r=face.getBoundingClientRect();look(((e.clientX-r.left)/r.width*2-1)*55,-((e.clientY-r.top)/r.height*2-1)*30)};
face.onpointerup=()=>drag=false;
document.querySelectorAll('[data-cmd]').forEach(b=>b.onclick=()=>{const t=b.getAttribute('data-cmd');send({t});if(t==='center')look(0,0,true)});
connect();
</script>
</body>
</html>
)HTML";
