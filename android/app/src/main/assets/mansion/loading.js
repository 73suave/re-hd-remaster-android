'use strict';
function loadingArt(stage,sd=0,st=-1,pd=0,pt=-1,fd=0,ft=-1,td=0,tt=-1,valid=0){
 const n=x=>x.toLocaleString('pt-BR');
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
 <text x="116" y="228" font-size="43">${['Lendo arquivos','Compilando shaders','Criando pipelines','Iniciando jogo'][stage]}</text>
 ${[['Shaders · processados',sd,st],['Pipelines',pd,pt],['Efeitos · índice',fd,ft],['Texturas · índice',td,tt]].map(([label,a,b],i)=>{
 const known=b>0, len=known?Math.round(620*Math.min(1,a/b)):0;
 const value=known?n(a)+' / '+n(b):b===0?'0 encontrados':'…';
 return `<g transform="translate(120 ${291+i*78})"><text font-size="25">${label}</text>
 <text x="630" font-size="23" font-family="monospace" text-anchor="end">${value}</text>
 <rect y="14" width="630" height="13" fill="#1c0a0c" stroke="#b8996d"/>
 <rect x="5" y="17" width="${len}" height="7" fill="url(#wine)"/></g>`
 }).join('')}
 <text x="120" y="612" font-size="19" fill="#dbc19e">${stage===3 && valid>0?n(valid)+' shaders válidos   ·   '+n(pd)+' pipelines prontas':'Índice local de recursos · entradas verificadas'}</text>
 </svg>`
}
if(typeof module!=='undefined')module.exports=loadingArt;
else {
 const panel=document.createElement('div');
 panel.style.cssText='position:fixed;inset:0;z-index:100;background:#090504 url(key.webp) center/100% 100%;overflow:hidden';
 panel.hidden=true;document.body.append(panel);
 let closed=false,last='';
 window.vc21Progress=(...args)=>{
   if(closed||last===args.join('/'))return;
   last=args.join('/'); panel.innerHTML=loadingArt(...args);
   panel.querySelector('svg').style.cssText='width:100%;height:100%';
   panel.hidden=false;
 };
 window.shaderProgress=()=>window.vc21Progress(0,0,-1,0,-1,0,-1,0,-1,0);
 window.hideLoading=()=>{closed=true;panel.hidden=true;panel.replaceChildren()};
}
