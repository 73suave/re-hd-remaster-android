'use strict';
const overlay=$('#overlay'),bar=$('aside'),pads={},touches=new Map();
const defaults={fps:[16,6,6.5],eye:[70,7,11],pause:[85,7,11],map:[95,7,11],
 w1:[5,17,10],w2:[11,17,10],w3:[17,17,10],w4:[23,17,10],
 stick:[11,73,32],run:[24,68,12],crouch:[24,85,12],
 light:[85,29,11],heal:[95,29,11],bomb:[85,41,11],swap:[95,41,11],knife:[85,53,11],dodge:[95,53,11],reload:[85,65,11],combo:[95,65,11],aim:[76,84,14],action:[85,84,14],fire:[95,84,17]};
const clone=o=>JSON.parse(JSON.stringify(o));
let layout=Object.assign(clone(defaults),read('layout',{})),hidden=read('hidden',false),autoHidden=false,editing=false,selected='fire',timer,snapshot;
const clamp=(x,l,h)=>Math.min(h,Math.max(l,x));
function arrange(){
 for(const [k,b] of Object.entries(pads)){
 const [x,y,s]=layout[k],h=Math.min(innerHeight*s/100,innerWidth*(k==='fps'?.108:.5)),w=k==='fps'?h*9:h;
 Object.assign(b.style,{width:w+'px',height:h+'px',left:clamp(innerWidth*x/100,w/2,innerWidth-w/2)+'px',top:clamp(innerHeight*y/100,h/2,innerHeight-h/2)+'px',fontSize:h*.4+'px',zIndex:k==='eye'?3:editing&&selected===k?2:1});
 b.hidden=k==='fps'?!cfg.fps:!editing&&k!=='eye'&&(hidden||autoHidden||!cfg.hud);
 b.classList.toggle('selected',editing&&selected===k)}
 pads.eye.style.opacity=hidden&&!editing?.55:1;
 pads.eye.classList.toggle('closed',hidden&&!editing)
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
 b.innerHTML=k==='stick'?'<i></i>':k==='fps'?'<span>— FPS</span><canvas width="280" height="64"></canvas><small>— ms</small>':'<img draggable="false" alt="" src="v3/'+k+'.png">';
 b.onpointerdown=e=>{
 e.preventDefault();b.setPointerCapture(e.pointerId);
 const r=b.getBoundingClientRect(),game=!editing&&k!=='eye'&&k!=='fps';
 touches.set(e.pointerId,{k,x:e.clientX-r.left-r.width/2,y:e.clientY-r.top-r.height/2,game});
 if(editing){edit(k);return}
 if(k==='eye'){timer=setTimeout(()=>edit('fire'),550);return}
 if(!game)return;
 b.classList.add('pressed');if(k==='stick')move(e);else {if(/^w[1-4]$/.test(k))equipped(+k[1]);emit(k,true)}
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
 const c=$('#fps canvas').getContext('2d');c.clearRect(0,0,280,64);
 c.lineWidth=3;c.lineCap='round';
 const y=v=>Math.max(4,Math.min(60,44-(v*cfg.target/1000-1)*55));
 for(let i=1;i<samples.length;i++){
 const x=278-(samples.length-1-i)*4.65;
 c.strokeStyle=Math.max(samples[i-1],samples[i])>1250/cfg.target?'#ff473a':'#efdbb8';
 c.beginPath();c.moveTo(x-4.65,y(samples[i-1]));c.lineTo(x,y(samples[i]));c.stroke()
 }
}
function equipped(slot){
 for(let i=1;i<=4;i++)pads['w'+i].classList.toggle('equipped',i===slot)
}
function showHud(){main.hidden=true;overlay.hidden=false;document.body.className=native?'':'demo';arrange()}
function back(){if(editing){layout=snapshot;editing=false;bar.hidden=true;arrange();return}
 releaseAll();if(native)send('back');else{overlay.hidden=true;main.hidden=false;render(0)}}
window.equipped=equipped;
window.onblur=releaseAll;window.onresize=arrange;window.oncontextmenu=()=>false;
window.onkeydown=e=>{if(e.key==='Escape')back()};
overlay.hidden=true;if(location.hash==='#hud')showHud();
