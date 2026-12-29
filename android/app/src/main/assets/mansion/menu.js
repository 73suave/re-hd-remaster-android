'use strict';
const $=s=>document.querySelector(s), main=$('main'), page=$('section'), native=window.Mansion;
const read=(k,d)=>{try{return JSON.parse(native?native.read(k):localStorage.getItem(k))??d}catch{return d}};
function save(k,v){const s=JSON.stringify(v);if(native)native.write(k,s);else localStorage.setItem(k,s)}
function button(parent,title,action,cls=''){
 const b=document.createElement('button');b.textContent=title;b.className=cls;
 b.onclick=action;parent.append(b);return b
}
const cfg=read('options',{resolution:'1280 × 720',driver:'RADV Xclipse',texture:'Alta',aa:'Desligado',target:30,shaders:true,eco:false,hud:true,fps:true});
let info={ready:!native,path:native?'Nenhuma pasta':'Demonstração',cache:false,device:'Android ARM64',version:'0.4-alfa'},tab=0;
const tabs=['Jogo','Imagem','Desempenho','Pasta do jogo','Sobre'];
tabs.forEach((t,i)=>{
 const b=button($('nav'),t,()=>render(i));
 const icon=document.createElement('i');icon.style.setProperty('--y',(-27.4-i*11.4)+'vh');b.prepend(icon)
});
function send(event,data={}){
 if(native)native.event(event,JSON.stringify(data));
 else if(event==='play')showHud();
 else if(event!=='settings')alert('Demonstração local. Esta ação depende do aplicativo Android.')
}
function updateInfo(data){if(data.driver){cfg.driver=data.driver;save('options',cfg)}Object.assign(info,data);render(tab)}
function render(i){
 tab=i;page.replaceChildren();main.className=i?'':'home';
 [...$('nav').children].forEach((n,j)=>n.classList.toggle('on',i===j));
 $('footer').textContent=cfg.resolution.split(' × ')[1]+'p  /  '+cfg.target+' FPS  /  Vulkan '+cfg.driver+'  /  ARM64';
 function add(tag,text='',cls='',parent=page){
 const e=document.createElement(tag);e.textContent=text;e.className=cls;parent.append(e);return e}
 add('span',info.ready?'● Pronto':'○ Selecione a pasta','',$('footer'));
 function row(name){const r=add('div','','row');add('label',name,'',r);return r}
 function set(k,v){cfg[k]=v;save('options',cfg);render(i);send('settings',cfg)}
 function choose(name,k,list){
 const r=row(name),move=d=>set(k,list[(list.indexOf(cfg[k])+d+list.length)%list.length]);
 button(r,'‹',()=>move(-1));const v=add('strong',cfg[k],'',r);
 if(k==='driver'&&cfg[k]==='Importar'){v.style.cursor='pointer';v.onclick=()=>send('importDriver')}
 button(r,'›',()=>move(1))}
 if(i)add('h1',tabs[i]);
 if(i===0){
 const b=button(page,info.ready?'':'Selecionar pasta do jogo',()=>info.ready?send('play',cfg):send('folder'),info.ready?'':'missing');
 b.id='play';b.setAttribute('aria-label',info.ready?'Jogar':b.textContent);return}
 if(i===1){
 choose('Resolução interna','resolution',['854 × 480','960 × 540','1280 × 720','2560 × 1440']);
 choose('Driver gráfico','driver',['RADV Xclipse','Sistema','Turnip','PowerVR','PanVK-Frist','PanVK-Faux1',...(info.importedDriver?[info.importedDriver]:[]),'Importar']);
 choose('Textura','texture',['Alta','Baixa','Mínima']);
 choose('Anti-aliasing','aa',['Desligado','MSAA 2x']);
 add('p','Alterações aplicadas ao iniciar o jogo.')}
 if(i===2){
 add('small',info.device);
 const r=row('Alvo de FPS');
 for(const v of [30,60])button(r,v===30?'30 FPS':'60 FPS (experimental)',()=>set('target',v),cfg.target===v?'active':'');
 for(const [k,t] of Object.entries({shaders:'Pré-compilar shaders',eco:'Modo economia',hud:'Controles na tela',fps:'Contador de FPS'})){
 const el=row(t);el.style.minHeight='9vh';
 const b=button(el,cfg[k]?'◆ Ligado':'◇ Desligado',()=>set(k,!cfg[k]),cfg[k]?'active':'');b.style.minHeight='7vh'}
 }
 if(i===3){
 add('small','Diretório ativo');const p=add('p',info.path.length>65?'…'+info.path.slice(-64):info.path);p.title=info.path;
 add('strong',info.ready?'✓ Verificado':'Pendente','',row('default.xex'));
 add('strong',info.cache?'✓ Pronto':'Pendente','',row('Cache de shaders'));
 const g=add('div','','grid');
 for(const [k,t] of Object.entries({folder:'Selecionar pasta',verify:'Verificar',clear:'Limpar cache de shaders',log:'Enviar log'}))
 button(g,t,()=>{if(k!=='clear'||confirm('Limpar cache de shaders?'))send(k)},k==='folder'?'active':'')}
 if(i===4){
 add('div','','type');const a=add('div','','about');
 add('h2','Resident Evil HD Remaster','',a);
 add('small','Xbox 360 → Android ARM64','',a);
 for(const t of ['Desenvolvedor    73suave','Arquitetura   arm64-v8a / Vulkan','Versão    '+info.version])add('div',t,'row',a);
 add('p','O aplicativo requer os arquivos originais do jogo.','',a)}
}
render(0);
// vc8: navegacao ordenada por controle fisico (GameSir).
// Cima/baixo percorrem TODOS os botoes visiveis em ordem
// (nav + secao), incluindo o JOGAR (#play); esquerda/direita
// espacial com fallback ordenado. Foco inicial = JOGAR na aba
// Jogo, visivel desde a abertura. A confirma, B volta,
// L1/L2 e R1/R2 trocam de aba. Chamado do Java via padNav.
let padFocus=null;
function padItems(){return [...document.querySelectorAll('nav button,section button')].filter(b=>b.offsetParent!==null)}
function padMark(){padItems().forEach(b=>b.classList.toggle('padfocus',b===padFocus))}
function padHome(){const items=padItems();padFocus=items.find(b=>b.id==='play')||items[0]||null;padMark()}
function padNav(action){
 if(action==='tab-'){render((tab+tabs.length-1)%tabs.length);padHome();return}
 if(action==='tab+'){render((tab+1)%tabs.length);padHome();return}
 if(action==='back'){if(tab!==0)render(0);padHome();return}
 if(action==='confirm'){if(padFocus&&padFocus.isConnected)padFocus.click();else{const p=$('#play');if(p)p.click()}return}
 const items=padItems();if(!items.length)return;
 if(!padFocus||!padFocus.isConnected||!items.includes(padFocus)){padHome();return}
 const idx=items.indexOf(padFocus);
 if(action==='down'){padFocus=items[(idx+1)%items.length];padMark();return}
 if(action==='up'){padFocus=items[(idx-1+items.length)%items.length];padMark();return}
 const r=padFocus.getBoundingClientRect(),cx=r.left+r.width/2,cy=r.top+r.height/2;
 let best=null,bestScore=1e18;
 for(const b of items){if(b===padFocus)continue;const q=b.getBoundingClientRect(),dx=q.left+q.width/2-cx,dy=q.top+q.height/2-cy;
  const ok=action==='left'?dx<-4:dx>4;
  if(!ok)continue;
  const score=Math.abs(dx)+Math.abs(dy)*3;
  if(score<bestScore){bestScore=score;best=b}}
 padFocus=best||items[(idx+(action==='right'?1:-1)+items.length)%items.length];
 padMark();
}
padHome();
