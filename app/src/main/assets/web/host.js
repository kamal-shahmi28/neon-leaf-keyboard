
/* Neon Leaf Android host layer: bridges the web keyboard to the real editor */
(function(){
 // --- speech recognition shim (WebView has none) ---
 function SR(){this.lang='bn-BD';this.continuous=false;this.interimResults=false;this.maxAlternatives=1}
 SR.prototype.start=function(){window.__nlRec=this;try{Android.srStart(this.lang||'bn-BD')}catch(e){}};
 SR.prototype.stop=function(){try{Android.srStop()}catch(e){}};
 SR.prototype.abort=function(){try{Android.srCancel()}catch(e){}};
 window.SpeechRecognition=SR;window.webkitSpeechRecognition=SR;
 window.__nlSR=function(t,d){const r=window.__nlRec;if(!r)return;
  if(t==='start'){r.onstart&&r.onstart();r.onaudiostart&&r.onaudiostart()}
  else if(t==='speechstart'){r.onspeechstart&&r.onspeechstart()}
  else if(t==='partial'||t==='final'){const res=[{isFinal:t==='final',length:1,0:{transcript:d,confidence:1}}];r.onresult&&r.onresult({resultIndex:0,results:res})}
  else if(t==='error'){r.onerror&&r.onerror({error:d})}
  else if(t==='end'){r.onend&&r.onend()}};
 // --- clipboard through the system ---
 try{Object.defineProperty(navigator,'clipboard',{configurable:true,value:{readText:()=>Promise.resolve(Android.getClip()),writeText:t=>{Android.setClip(String(t));return Promise.resolve()}}})}catch(e){}
 window.nlClipChanged=function(t){try{if(typeof cadd==='function')cadd(t);if(typeof chipShow==='function')chipShow(t)}catch(e){}};
 // --- never learn words in private (password) fields ---
 window.NL_PRIVATE=false;
 ['wlearn','bgLearn'].forEach(n=>{try{const o=window[n];if(typeof o==='function'){window[n]=function(){if(window.NL_PRIVATE)return;return o.apply(this,arguments)}}}catch(e){}});
 // --- text mirror <-> editor ---
 let L={v:out.value,s:out.selectionStart,e:out.selectionEnd};
 const snap=()=>({v:out.value,s:out.selectionStart,e:out.selectionEnd});
 window.hostCtx=function(b,s,a,priv){window.NL_PRIVATE=!!priv;if(typeof si!=='undefined'&&si)return;out.value=b+s+a;out.setSelectionRange(b.length,b.length+s.length);L=snap();try{capCheck()}catch(e){}try{sgUpdate()}catch(e){}};
 function sync(){if(typeof si!=='undefined'&&si&&window.__nlSiSync&&window.__nlSiSync())return;const c=snap();if(c.v===L.v&&c.s===L.s&&c.e===L.e)return;
  const v=c.v,o=L.v;let a=0;const m=Math.min(v.length,o.length);while(a<m&&v.charCodeAt(a)===o.charCodeAt(a))a++;
  let x=o.length,y=v.length;while(x>a&&y>a&&o.charCodeAt(x-1)===v.charCodeAt(y-1)){x--;y--}
  if(a>0){const q=o.charCodeAt(a-1);if(q>=0xD800&&q<=0xDBFF)a--}
  if(x<o.length&&y<v.length){const q=o.charCodeAt(x);if(q>=0xDC00&&q<=0xDFFF){x++;y++}}
  const ins=v.slice(a,y);const edit=(x>a||y>a);
  const msg={edit:edit?1:0,a:a,b:x,ins:ins,ps:L.s,pe:L.e,ss:c.s,se:c.e};
  L=c;try{Android.edit(JSON.stringify(msg))}catch(e){}}
 out.addEventListener('input',sync);setInterval(sync,30);
 // --- language menu must stay inside the keyboard area
 try{const _op=window.openPop;if(typeof _op==='function'){window.openPop=function(){_op.apply(this,arguments);try{const p=document.getElementById('pop');if(p&&p.style.display==='block'){const lb=document.querySelector('#rows [data-f=lang]'),k=document.getElementById('kb').getBoundingClientRect();const t=lb?lb.getBoundingClientRect().top:k.bottom-60;p.style.maxHeight=Math.max(110,Math.floor(t-k.top-8))+'px';p.style.overflowY='auto';const bs=p.querySelectorAll('button');if(bs.length){const M=Math.max(110,Math.floor(t-k.top-8));const hh=Math.min(34,Math.max(24,Math.floor((M-16)/bs.length)-4));bs.forEach(x=>{x.style.setProperty('height',hh+'px','important');x.style.setProperty('line-height',hh+'px','important');x.style.setProperty('margin','2px 0','important');x.style.fontSize='15px'})}}}catch(e){}}}}catch(e){}
 // --- layout reporting (height of the keyboard + room for key bubbles) ---
 let lastRep='',lastSheet=false,down=false,PAD=28,lastFull=false,shrinkT=0;
 const HT=document.documentElement;
 function sheetWait(){const s=document.getElementById('sh');if(!s)return;s.classList.add('shw');let n=0;const t=setInterval(()=>{n++;if(innerHeight>=screen.height-10||n>16){clearInterval(t);s.classList.remove('shw')}},30)}
 function report(){const kb=document.getElementById('kb'),sh=document.getElementById('sh');if(!kb)return;
  const sheet=!!(sh&&sh.classList.contains('on'));
  const md=HT.dataset.md||'',mde=HT.dataset.mde||'';
  const fl=md==='fl';
  if(sheet&&!lastSheet)sheetWait();lastSheet=sheet;
  // while the user drags / resizes the keyboard the window is not resized (that made it shake)
  if(down&&mde)return;
  const full=sheet||fl||!!mde;
  // leaving a full-screen state: wait a moment so the screen does not jump
  if(!full&&lastFull){if(!shrinkT)shrinkT=setTimeout(()=>{lastFull=false;shrinkT=0;report()},300);return}
  lastFull=full;
  const pad=full?0:PAD;HT.style.setProperty('--xt',pad+'px');
  const r=kb.getBoundingClientRect();
  const h=full?Math.round(screen.height):Math.ceil(r.height)+pad;
  // floating keyboard: only the keyboard itself takes touches, the app stays usable
  const reg=(fl&&!sheet&&!mde)?[Math.floor(r.left),Math.floor(r.top),Math.ceil(r.right),Math.ceil(r.bottom)]:null;
  const k=h+'|'+pad+'|'+full+'|'+(reg?reg.join(','):'');if(k===lastRep)return;lastRep=k;
  try{if(reg)Android.region(reg[0],reg[1],reg[2],reg[3]);else Android.region(0,0,0,0)}catch(e){}
  try{Android.layout(h,pad,full)}catch(e){}}
 document.addEventListener('pointerdown',()=>{down=true},true);
 const up=()=>{if(!down)return;down=false;setTimeout(report,180)};
 document.addEventListener('pointerup',up,true);document.addEventListener('pointercancel',up,true);
 try{new ResizeObserver(report).observe(document.getElementById('kb'))}catch(e){}
 try{new MutationObserver(report).observe(document.getElementById('sh'),{attributes:true,attributeFilter:['class']})}catch(e){}
 try{new MutationObserver(report).observe(HT,{attributes:true,attributeFilter:['data-md','data-mde']})}catch(e){}
 setInterval(report,500);report();
 window.addEventListener('load',()=>{report();try{Android.ready()}catch(e){}});
 // --- typing into the settings search box / dictionary box with this keyboard itself ---
 let si=null,sv=null;
 function siSet(inp){if(si===inp)return;siEnd();si=inp;sv=snap();try{inp.setAttribute('inputmode','none')}catch(e){}
  out.value=inp.value;out.setSelectionRange(out.value.length,out.value.length);L=snap();
  const sh=document.getElementById('sh');if(sh){sh.classList.add('pv','si');try{pvLayout(true)}catch(e){}}}
 function siEnd(){if(!si)return;si=null;const sh=document.getElementById('sh');
  if(sh){sh.classList.remove('si');try{if(!(isThm()&&pvOn)){sh.classList.remove('pv');pvLayout(false)}}catch(e){}}
  if(sv){out.value=sv.v;try{out.setSelectionRange(sv.s,sv.e)}catch(e){}L=snap();sv=null}}
 window.nlSiEnd=siEnd;
 document.addEventListener('pointerdown',e=>{const t=e.target;if(!t||!t.closest)return;
  const inp=t.closest('#sh input[type=text],#sh input:not([type]),#sh #sq,#sh #dw');
  if(inp){siSet(inp);return}
  if(si&&!t.closest('#kb')&&!t.closest('#pop')&&!t.closest('#sg'))siEnd()},true);
 const _sync=sync;
 function siSync(){if(!si)return false;let v=out.value;const enter=v.indexOf('\n')>=0;if(enter)v=v.replace(/\n/g,'');
  if(si.value!==v){si.value=v;si.dispatchEvent(new Event('input',{bubbles:true}))}
  if(enter){out.value=v;siEnd();return true}
  L=snap();return true}
 window.__nlSiSync=siSync;
})();
