'use strict';
const overlay=$('#overlay'),bar=$('aside'),pads={},touches=new Map();
const icons={
 eye:'M2 12Q12 -2 22 12Q12 26 2 12Z M16 12a4 4 0 1 1-8 0a4 4 0 1 1 8 0',
 pause:'M8 5v14M16 5v14',map:'M2 6l7-3 7 3 6-3v15l-6 3-7-3-7 3zM9 3v15M16 6v15',
 w1:'M2 6h20v5H10l-3 9H2l3-10H2zM9 14h5v-3',
 w2:'M1 15l8-5h14M2 15v4l9-6h9M10 10v3',
 w3:'M1 9h16v2h6M2 14l5-3h10M9 11l-2 7M13 11l3 6h3l-3-6',
 w4:'M3 7h18v6H9l-3 6H2l3-8H3zM14 7v6M18 7v6',
 heal:'M9 3h6v6h6v6h-6v6H9v-6H3V9h6z',
 light:'M3 18l10-10 1-4 6 6-4 1L6 21zM18 4l3-2M21 7h2',
 swap:'M3 8h18l-5-5M21 16H3l5 5',
 knife:'M3 21L13 8l3 3zM11 6l7 7M15 9l6-6',
 bomb:'M9 8V3h8l4 6M15 8V3M6 9Q0 21 12 22Q24 21 18 9ZM5 15h14M12 10v11',
 reload:'M21 12a9 9 0 1 1-3-7l-1-4M18 5h-6M9 10v6M13 10v6',
 aim:'M20 12a8 8 0 1 1-16 0a8 8 0 1 1 16 0M12 1v7M12 16v7M1 12h7M16 12h7',
 fire:'M8 21V10Q8 5 12 2Q16 5 16 10v11zM8 17h8M8 11h8',
 action:'M8 21l-6-9q0-3 5 1V5q1-3 3 0v6-9q2-2 3 0v9-7q2-2 3 0v8-5q2-2 3 0v9l-3 5z',
 run:'M15 4a1.5 1.5 0 1 0 3 0a1.5 1.5 0 1 0-3 0M5 9l4-3 5 2-5 6 6 1-2 7M14 8l2 4 5-2M9 14l-6 6',
 crouch:'M16 6a2 2 0 1 0 4 0a2 2 0 1 0-4 0M14 8l-7 6 8 1-2 6h5M7 14l-4 6M12 10l5 3 5-3'};
icons.dodge=icons.run+'M1 8Q4 1 12 2';icons.combo=icons.aim+'M10 14l9-9';
const defaults={fps:[16,6,6],eye:[70,7,11],pause:[85,7,11],map:[95,7,11],
 w1:[5,17,10],w2:[11,17,10],w3:[17,17,10],w4:[23,17,10],
 stick:[11,73,32],run:[24,68,12],crouch:[24,85,12],
 light:[85,29,11],heal:[95,29,11],bomb:[85,41,11],swap:[95,41,11],knife:[85,53,11],dodge:[95,53,11],reload:[85,65,11],combo:[95,65,11],aim:[76,84,14],action:[85,84,14],fire:[95,84,17]};
const clone=o=>JSON.parse(JSON.stringify(o));
let layout=Object.assign(clone(defaults),read('layout',{})),hidden=read('hidden',false),autoHidden=false,editing=false,selected='fire',timer,snapshot;
const clamp=(x,l,h)=>Math.min(h,Math.max(l,x));
function arrange(){
 for(const [k,b] of Object.entries(pads)){
 const [x,y,s]=layout[k],h=Math.min(innerHeight*s/100,innerWidth*(k==='fps'?.108:.5)),w=k==='fps'?h*8:h;
 Object.assign(b.style,{width:w+'px',height:h+'px',left:clamp(innerWidth*x/100,w/2,innerWidth-w/2)+'px',top:clamp(innerHeight*y/100,h/2,innerHeight-h/2)+'px',fontSize:h*.4+'px',zIndex:k==='eye'?3:editing&&selected===k?2:1});
 b.hidden=k==='fps'?!cfg.fps:!editing&&k!=='eye'&&(hidden||autoHidden||!cfg.hud);
 b.classList.toggle('selected',editing&&selected===k)}
 pads.eye.style.opacity=hidden&&!editing?.55:1;
 pads.eye.querySelector('.slash').style.display=hidden?'':'none'
}
function emit(k,v){if(native)native.event('input',JSON.stringify({key:k,value:v}))}
function release(id){
 const t=touches.get(id);if(!t)return;
 touches.delete(id);const k=t.k;
 if(k==='eye')clearTimeout(timer);
 if(!t.game||[...touches.values()].some(a=>a.k===k))return;
 pads[k].classList.remove('pressed');
 if(k==='stick'){pads.stick.firstChild.style.translate='';emit(k,[0,0])}else emit(k,false)
}
function releaseAll(){for(const id of [...touches.keys()])release(id)}
function move(e){
 const t=touches.get(e.pointerId);if(!t)return;
 const {k,x,y}=t,b=pads[k],r=b.getBoundingClientRect();
 if(editing){
 if(k!==selected)return;
 layout[k][0]=100*clamp(e.clientX-x,r.width/2,innerWidth-r.width/2)/innerWidth;
 layout[k][1]=100*clamp(e.clientY-y,r.height/2,innerHeight-r.height/2)/innerHeight;
 arrange();return}
 if(k==='stick'){
 const a=e.clientX-r.left-r.width/2,d=e.clientY-r.top-r.height/2,f=Math.max(r.width*.38,Math.hypot(a,d));
 b.firstChild.style.translate=(a/f*r.width*.38)+'px '+(d/f*r.width*.38)+'px';emit(k,[a/f,d/f])}
}
function toggle(){releaseAll();if(autoHidden){autoHidden=false;hidden=false}else hidden=!hidden;save('hidden',hidden);arrange()}
function setAutoHidden(v){autoHidden=!!v;if(autoHidden)releaseAll();arrange()}
function edit(k){
 if(!editing){releaseAll();snapshot=clone(layout);editing=true}
 selected=k;bar.hidden=false;bar.replaceChildren();
 const slider=document.createElement('input');slider.type='range';slider.min=60;slider.max=180;slider.step=5;
 slider.value=Math.round(layout[k][2]*100/defaults[k][2]);
 const label=document.createElement('span');label.textContent=' '+slider.value+'%';
 slider.oninput=()=>{layout[k][2]=defaults[k][2]*slider.value/100;label.textContent=' '+slider.value+'%';arrange()};
 bar.append('Tamanho ',slider,label,document.createElement('br'));
 function finish(ok){releaseAll();if(ok)save('layout',layout);else layout=snapshot;editing=false;bar.hidden=true;arrange()}
 button(bar,'Salvar',()=>finish(true),'active');button(bar,'Cancelar',()=>finish(false));
 button(bar,'Padrão',()=>{layout=clone(defaults);edit(k)});
 button(bar,'↕',()=>bar.classList.toggle('low'));arrange()
}
for(const k of Object.keys(defaults)){
 const b=pads[k]=document.createElement('button');b.id=k;b.className='pad';b.setAttribute('aria-label',k==='eye'?'Mostrar ou ocultar HUD. Segure para editar':k);overlay.append(b);
 b.innerHTML=k==='stick'?'<i></i>':k==='fps'?'<span>— FPS</span><canvas width="140" height="42"></canvas><small style="font:inherit">— ms</small>':'<svg viewBox="0 0 24 24"><path d="'+icons[k]+'"/>'+(k==='eye'?'<path class="slash" d="M3 3L21 21"/>':'')+'</svg>';
 b.onpointerdown=e=>{
 e.preventDefault();b.setPointerCapture(e.pointerId);
 const r=b.getBoundingClientRect(),game=!editing&&k!=='eye'&&k!=='fps';
 touches.set(e.pointerId,{k,x:e.clientX-r.left-r.width/2,y:e.clientY-r.top-r.height/2,game});
 if(editing){edit(k);return}
 if(k==='eye'){timer=setTimeout(()=>edit('fire'),550);return}
 if(!game)return;
 b.classList.add('pressed');if(k==='stick')move(e);else emit(k,true)
 };
 b.onpointermove=move;b.onpointerup=e=>{
 const tap=touches.has(e.pointerId)&&!editing&&k==='eye';release(e.pointerId);if(tap)toggle()};
 b.onlostpointercapture=b.onpointercancel=e=>release(e.pointerId)
}
const samples=[];
function stats(fps,ms,temp){
 if(!Number.isFinite(ms)||!Number.isFinite(fps))return;
 samples.push(ms);if(samples.length>60)samples.shift();
 $('#fps span').textContent=Math.round(fps)+' FPS';
 $('#fps small').textContent=ms.toFixed(1)+' ms'+(Number.isFinite(temp)?' '+temp.toFixed(1)+'°':'');
 const c=$('canvas').getContext('2d');c.clearRect(0,0,140,42);
 samples.forEach((v,i)=>{c.fillStyle=v>1250/cfg.target?'#f04844':'#efdbb8';c.fillRect(i*2.3,42,2,-Math.min(42,v*cfg.target*.022))})
}
function showHud(){main.hidden=true;overlay.hidden=false;document.body.className=native?'':'demo';arrange()}
function back(){if(editing){layout=snapshot;editing=false;bar.hidden=true;arrange();return}
 releaseAll();if(native)send('back');else{overlay.hidden=true;main.hidden=false;render(0)}}
window.onblur=releaseAll;window.onresize=arrange;window.oncontextmenu=()=>false;
window.onkeydown=e=>{if(e.key==='Escape')back()};
overlay.hidden=true;if(location.hash==='#hud')showHud();
