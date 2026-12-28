'use strict';
function loadingArt(stage,done,total,phase=0){
 const known=total>0, percent=known?Math.min(1,Math.max(0,done/total)):0;
 const n=x=>x.toLocaleString('pt-BR');
 const title=['Lendo arquivos','Compilando shaders','Criando pipelines'][stage];
 const count=known?n(done)+' / '+n(total):done?n(done)+' encontrados':'Contando…';
 const x=120+(known?0:phase*480), w=known?630*percent:150;
 return `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 1536 709" width="1536" height="709" preserveAspectRatio="none" fill="#f5e2c1" font-family="serif">
 <defs>
 <linearGradient id="shade"><stop stop-color="#080305" stop-opacity=".5"/><stop offset=".45" stop-color="#070304" stop-opacity=".68"/><stop offset=".7" stop-opacity="0"/></linearGradient>
 <linearGradient id="wine"><stop stop-color="#620810"/><stop offset=".8" stop-color="#ba1524"/><stop offset="1" stop-color="#ff6642"/></linearGradient>
 <radialGradient id="glint"><stop stop-color="#ffd289"/><stop offset="1" stop-color="#f33" stop-opacity="0"/></radialGradient>
 </defs>
 <path d="M0 0H1536V709H0Z" fill="url(#shade)"/>
 <g transform="translate(155 130)" stroke="#dbba86" fill="none">
 <circle r="31"/><circle r="26"/>
 ${Array.from({length:8},(_,i)=>`<g transform="rotate(${i*45})"><path d="M0 0L-6 -6L0 -${i%2?23:41}Z" fill="#dfbf8b"/><path d="M0 0L6 -6L0 -${i%2?23:41}Z"/></g>`).join('')}</g>
 <text x="213" y="126" font-size="29" letter-spacing="4">RESIDENT EVIL</text>
 <text x="216" y="154" font-size="16" letter-spacing="7" fill="#cdad81">HD REMASTER</text>
 <text x="119" y="274" font-size="19" letter-spacing="4" fill="#d7b386">ETAPA  0${stage+1}  /  03</text>
 <text x="116" y="351" font-size="62">${title}</text>
 <g font-family="monospace" font-size="25">
 <text x="120" y="419">${count}</text>
 <text x="750" y="419" text-anchor="end">${known?Math.floor(done*100/total)+'%':''}</text></g>
 <rect x="115" y="445" width="640" height="18" fill="#1c0a0c" stroke="#b8996d"/>
 <path d="M95 454l9-6 9 6-9 6zM757 454l9-6 9 6-9 6z" fill="#dcb782"/>
 <g id="runner" transform="translate(${x} 454)">
 <rect y="-5" width="${w}" height="10" fill="url(#wine)"/>
 <g transform="translate(${w} 0)"><circle r="22" fill="url(#glint)"/><path d="M-6 0L0 -7L6 0L0 7Z" fill="#fff2ca"/></g></g>
 ${['Arquivos','Shaders','Pipelines'].map((s,i)=>`<g transform="translate(${129+i*233} 532)" fill="${i<=stage?'#f1dab6':'#bda992'}"><path d="M-8 0L0 -8L8 0L0 8Z" stroke="#cfa875" fill="${i===stage?'#ba1524':i<stage?'#dbbb83':'#211613'}"/><text x="22" y="8" font-size="25">${s}</text></g>`).join('')}
 </svg>`
}
if(typeof module!=='undefined')module.exports=loadingArt;
else {
 const panel=document.createElement('div');
 panel.style.cssText='position:fixed;inset:0;z-index:100;background:#090504 url(key.webp) center/100% 100%;overflow:hidden';
 panel.hidden=true;document.body.append(panel);
 let last='',animation;
 window.shaderProgress=(stage,done=0,total=0)=>{
 if(![0,1,2].includes(stage))return;
 total=Math.max(0,Math.floor(Number(total)||0));done=Math.max(0,Math.floor(Number(done)||0));
 if(total)done=Math.min(done,total);
 const id=[stage,done,total].join('/');
 if(last===id)return;
 const oldTime=animation?.currentTime||0;
 animation?.cancel();animation=null;last=id;
 panel.hidden=false;panel.innerHTML=loadingArt(stage,done,total);
 const svg=panel.firstChild;svg.style.cssText='width:100%;height:100%';
 const runner=panel.querySelector('#runner');
 if(!total){
 animation=runner.animate([{transform:'translate(120px,454px)'},{transform:'translate(600px,454px)'}],{duration:1300,direction:'alternate',iterations:Infinity,easing:'ease-in-out'});
 animation.currentTime=oldTime
 }else animation=runner.querySelector('circle').animate([{opacity:.35},{opacity:1}],{duration:750,iterations:Infinity,direction:'alternate'})
 };
 window.hideLoading=()=>{animation?.cancel();animation=null;panel.hidden=true;panel.replaceChildren();last=''};
}
