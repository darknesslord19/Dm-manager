/* Android uygulamasında örnek (sanal) dosyaların yerine gerçek dosya işlemlerini koyar. */
if(window.Android){(()=>{
const join=p=>'/'+p.join('/'), child=(p,k)=>(join(p)+'/'+k).replace(/\/+/g,'/'), pathOf=k=>child(cur().p,k);
const cache=new Map, q=encodeURIComponent;
node=p=>{const path=join(p);if(cache.has(path))return cache.get(path);
const r=JSON.parse(Android.list(path));let d=null;
if(r){d={t:'d',ch:Object.create(null),m:0,perm:'rwxr-xr-x',archive:!!r.archive};
for(const e of r.items){const x=ext(e.n),n={t:e.d?'d':'f',m:e.m,size:e.s,perm:e.p,path:child(p,e.n)};
 if(e.d)n.ch={};else if(x==='zip'||x==='jar')n.t='z';
 else if(!r.archive&&x==='apk')n.apk={signed:true};
 if(!e.d&&!r.archive&&/^(jpe?g|png|webp|gif|mp4|mkv|webm|3gp)$/.test(x))n.thumb=true;
 d.ch[e.n]=n}}
cache.set(path,d);return d};
size=n=>n.size||0;
const fico0=fico;
fico=(k,n)=>n.apk?`<div class="ic apk"><img src="/apkicon?p=${q(n.path)}" alt="" loading="lazy"></div>`:n.thumb?`<div class="ic thumb"><img src="/thumb?p=${q(n.path)}" alt="" loading="lazy"></div>`:fico0(k,n);
const style=document.createElement('style');style.textContent='.ic img{width:100%;height:100%;object-fit:cover}.ic.apk img{object-fit:contain}#busy{position:fixed;inset:0;z-index:30;background:#0007;display:none;place-items:center}#busy div{background:var(--card);padding:18px 26px;border-radius:4px}';document.head.append(style);
document.body.insertAdjacentHTML('beforeend','<div id="busy" role="status"><div>İşleniyor…</div></div>');

/* uzun işler */
let seq=0,pending=0;const wait=new Map;
window.DM={done(id,r){wait.get(id)(r);wait.delete(id)}};
const call=(op,args)=>new Promise((ok,no)=>{const id=++seq;pending++;$('#busy').style.display='grid';
wait.set(id,r=>{if(!--pending)$('#busy').style.display='none';r.error?no(Error(r.error)):ok(r.ok)});Android.run(id,op,JSON.stringify(args))});
const act=async(fn,msg)=>{try{await fn();if(msg)toast(msg)}catch(e){toast(e.message)}cur().sel.clear();render()};
const readOnly=()=>{if(node(cur().p)?.archive){toast('Arşiv içi salt okunur. Önce çıkart.');return true}return false};
const exists=(p,k)=>k in (node(p)?.ch||{});

const render0=render;render=()=>{cache.clear();render0()};
const gb=b=>mt(b);
diskText=()=>{const d=JSON.parse(Android.disk(node(cur().p)?cur().p.length?join(cur().p):'/':'/'));return d?`${gb(d.total-d.free)}/${gb(d.total)}`:'-'};
usage=p=>{const d=JSON.parse(Android.disk(p));if(!d||!d.total)return[0,'-'];return[Math.round((d.total-d.free)/d.total*100),`${gb(d.total-d.free)} kullanıldı, ${gb(d.free)} kullanılabilir`]};
const soon=name=>dlg(name,'<div style="padding:8px">Bu özellik sonraki aşamada eklenecek.</div>');
feature=name=>soon(name);ftp=()=>soon('Uzak Yönetici');addNet=()=>soon('Ağ depolama');quit=()=>Android.exit();

transfer=(keys,move,quick)=>{const to=join(other().p),paths=keys.map(pathOf);
if(node(other().p)?.archive)return toast('Arşivin içine yazılamaz');if(move&&readOnly())return;
const run=()=>act(()=>call('transfer',{paths,to,move:!!move}),keys.length+' öğe '+(move?'taşındı':'kopyalandı'));
if(quick)return run();dlg(move?'Taşı':'Kopyala',kv([['Öğeler',keys.join(', ')],['Hedef',to]]),[['İptal'],['Onayla',()=>{run()}]])};

/* geri dönüşüm kutusu: .DMTrash/<kimlik>/{from.txt, data/<ad>} */
const TRASH='/storage/emulated/0/.DMTrash';
const toTrash=async paths=>{const ensure=async p=>{if(Android.list(p)==='null')await call('mkdir',{path:p})};await ensure(TRASH);
let i=0;for(const src of paths){const box=TRASH+'/'+Date.now()+'_'+i++;await ensure(box);await ensure(box+'/data');
const e=Android.save(box+'/from.txt',src.slice(0,src.lastIndexOf('/'))||'/');if(e)throw Error(e);await call('transfer',{paths:[src],to:box+'/data',move:true})}};
remove=keys=>{if(readOnly())return;const paths=keys.map(pathOf),inTrash=paths[0].startsWith(TRASH);
const m=dlg(keys.length+' öğe silinsin mi?',inTrash?'<div style="padding:8px">Kalıcı olarak silinecek.</div>':'<label class="mi"><input type="checkbox" checked> Geri dönüşüm kutusuna taşı</label>',[['İptal'],['Sil',()=>{const soft=!inTrash&&m.querySelector('input').checked;act(()=>soft?toTrash(paths):call('delete',{paths}),soft?'Kutuya taşındı':'Silindi')}]])};
bin=()=>{const names=p=>Object.keys(node(p)?.ch||{});cache.clear();const root=TRASH.slice(1).split('/');
const items=names(root).flatMap(id=>{const r=JSON.parse(Android.read(TRASH+'/'+id+'/from.txt'));return names([...root,id,'data']).map(k=>({id,k,from:r.text}))});
full('Geri dönüşüm ('+items.length+')',[['Kutuyu boşalt',()=>dlg('Kalıcı olarak silinsin mi?','',[['İptal'],['Boşalt',()=>{act(()=>call('delete',{paths:[TRASH]}),'Kutu boşaltıldı').then(bin)}]])]],
items.map((t,i)=>`<button class="mi" data-i="${i}"><div class="nm"><b>${esc(t.k)}</b><span>${esc(t.from)} · geri yüklemek için dokun</span></div></button>`).join('')||'<div class="empty">Kutu boş</div>');
$('#fbody').querySelectorAll('button').forEach(b=>b.onclick=()=>{const t=items[b.dataset.i];act(async()=>{await call('transfer',{paths:[TRASH+'/'+t.id+'/data/'+t.k],to:t.from,move:true});await call('delete',{paths:[TRASH+'/'+t.id]})},'Geri yüklendi').then(bin)})};

rename=k=>{if(readOnly())return;const p=[...cur().p];ask('Yeniden adlandır',k,v=>{if(v===k)return;if(!valid(v))return toast('Geçersiz ad');act(()=>call('rename',{path:child(p,k),to:child(p,v)}))})};
batch=keys=>{if(readOnly())return;const p=[...cur().p];const m=dlg('Toplu adlandır','<input class="fld" value="dosya_{n}{ext}"><div style="padding:4px;color:var(--mu)">{n} sıra · {name} eski ad · {ext} uzantı</div>',[['İptal'],['Uygula',()=>{
const pat=m.querySelector('input').value,plan=keys.map((k,i)=>{const x=ext(k),base=x?k.slice(0,-x.length-1):k;return[k,pat.replaceAll('{n}',i+1).replaceAll('{name}',base).replaceAll('{ext}',x?'.'+x:'')]});
const news=plan.map(x=>x[1]);if(new Set(news).size!==news.length||news.some(v=>!valid(v)||exists(p,v)&&!keys.includes(v))){toast('Adlar çakışıyor veya geçersiz');return false}
act(async()=>{const tmp=Date.now();for(let i=0;i<plan.length;i++)await call('rename',{path:child(p,plan[i][0]),to:child(p,'.dm'+tmp+'_'+i)});
for(let i=0;i<plan.length;i++)await call('rename',{path:child(p,'.dm'+tmp+'_'+i),to:child(p,plan[i][1])})},'Adlandırıldı')}]])};
zip=keys=>{const paths=keys.map(pathOf),to=join(other().p);if(node(other().p)?.archive||readOnly())return;
ask('Arşiv adı (diğer panele)',(keys.length===1?keys[0]:'arsiv')+'.zip',v=>{if(!valid(v))return toast('Geçersiz ad');act(()=>call('zip',{paths,to,name:v}),'Arşiv oluşturuldu')})};
unzip=k=>act(()=>call('unzip',{path:pathOf(k),to:join(other().p),name:k.replace(/\.(zip|apk|jar)$/i,'')}),'Diğer panele çıkarıldı');
acts.new=()=>{if(readOnly())return;const p=[...cur().p];const mk=op=>()=>{const v=m.querySelector('input').value.trim();if(!valid(v)){toast('Geçersiz ad');return false}act(()=>call(op,{path:child(p,v)}))};
const m=dlg('Oluştur','<input class="fld" aria-label="Ad">',[['İptal'],['Dosya',mk('touch')],['Klasör',mk('mkdir')]]);m.querySelector('input').focus()};

/* açma, düzenleme */
const editor0=editor;
editor=(k,n)=>{const path=n.path||pathOf(k);const r=n.path?JSON.parse(Android.read(path)):{text:''};
if(r.error)return toast(r.error);if(r.binary!=null)return hex(k,n);let text=r.text;
editor0(k,{t:'f',size:1,get c(){return text},set c(v){const e=Android.save(path,v);if(e){toast(e);throw Error(e)}text=v;cache.clear()}})};
hex=(k,n)=>{const r=JSON.parse(Android.read(n.path||pathOf(k)));if(r.error)return toast(r.error);
const b=(r.binary!=null?Uint8Array.from(atob(r.binary),c=>c.charCodeAt(0)):new TextEncoder().encode(r.text)).slice(0,4096);let s='';
for(let i=0;i<b.length;i+=8){const row=[...b.slice(i,i+8)];s+=i.toString(16).padStart(6,'0')+'  '+row.map(x=>x.toString(16).padStart(2,'0')).join(' ').padEnd(23)+'  '+row.map(x=>x>31&&x<127?String.fromCharCode(x):'.').join('')+'\n'}
full('Hex · '+k,[],`<div class="mono">${esc(s)}${b.length===4096?'\n(ilk 4 KB)':''}</div>`)};
open=k=>{const n=node(cur().p).ch[k];if(!n)return;if(n.apk)return apkInfo(k,n);if(n.t!=='f')return go(A,[...cur().p,k]);
if(/^(jpe?g|png|webp|gif|mp4|mkv|webm|3gp|mp3|wav|ogg|m4a|flac|pdf|apk|docx?|xlsx?)$/.test(ext(k))){if(node(cur().p).archive)return toast('Önce arşivden çıkart');return Android.open(n.path,false)}
editor(k,n)};
openWith=(k,n)=>opts('İle aç',[['Metin editörü',()=>editor(k,n)],['Hex görüntüleyici',()=>hex(k,n)],['Başka uygulama',()=>Android.open(n.path,false)]]);
share=keys=>{const n=node(cur().p).ch[keys[0]];if(keys.length>1||n.t==='d'||node(cur().p).archive)return toast('Tek bir dosya seç');Android.open(n.path,true)};
diff=([a,b])=>{const x=JSON.parse(Android.read(pathOf(a))),y=JSON.parse(Android.read(pathOf(b)));if(x.text==null||y.text==null)return toast('İki metin dosyası seç');
const l=x.text.split('\n'),r=y.text.split('\n');let h='';for(let i=0;i<Math.max(l.length,r.length);i++)h+=l[i]===r[i]?'  '+esc(l[i])+'\n':(l[i]!=null?`<span style="color:var(--dg)">- ${esc(l[i])}</span>\n`:'')+(r[i]!=null?`<span class="s">+ ${esc(r[i])}</span>\n`:'');full(a+' ↔ '+b,[],`<div class="mono">${h}</div>`)};

/* bilgiler */
hash=(k,n)=>call('hash',{path:n.path}).then(h=>dlg('Sağlama değerleri',kv(Object.entries(h)))).catch(e=>toast(e.message));
props=k=>{const n=node(cur().p).ch[k],d=new Date(n.m);
dlg('Özellik',kv([['Adı',k],['Üstöğe',join(cur().p)+'/'],['Tür',n.t==='d'?'Klasör':'Dosya'],['Boyut',n.t==='d'?'-':mt(n.size)+' ('+n.size+')'],['Değiştirilen',d.toLocaleDateString('sv')+' '+d.toLocaleTimeString('tr-TR')],['Erişim',[...n.perm.slice(0,3)].map((c,i)=>c==='-'?'':['okuma','yazma','çalıştırma'][i]).filter(Boolean).join(', ')]]),
[['Kapat'],...(n.t==='d'?[]:[['Sağlama toplamı',()=>{hash(k,n);return false}]])]);$('#modal .acts').classList.add('col')};
analyze=()=>{const p=join(cur().p);call('sizes',{path:p}).then(l=>{l.sort((a,b)=>b[1]-a[1]);const total=l.reduce((a,x)=>a+x[1],0)||1;
full('Depolama analizi',[],`<div style="padding:12px"><h4>${esc(p)} · ${mt(total)}</h4>${l.map(([k,s])=>`<div style="padding:7px 4px">${esc(k)} — ${mt(s)} (%${(s/total*100).toFixed(1)})<div class="bar"><i style="width:${s/total*100}%"></i></div></div>`).join('')||'<div class="empty">Boş klasör</div>'}</div>`)}).catch(e=>toast(e.message))};
search=()=>{const base=join(cur().p);const f=full('Ara: '+base,[],'<form style="padding:8px"><input class="fld" placeholder="Dosya adı yaz, Enter"><label><input type="checkbox"> İçerikte de ara</label></form><div id="res"></div>');
const inp=f.querySelector('.fld'),chk=f.querySelector('[type=checkbox]');f.querySelector('form').onsubmit=e=>{e.preventDefault();if(!inp.value)return;
call('search',{path:base,q:inp.value,content:chk.checked}).then(out=>{const res=$('#res');if(!res)return;res.innerHTML=out.map(([k,p],i)=>`<button class="mi" data-i="${i}"><div class="nm"><b>${esc(k)}</b><span>${esc(p)}</span></div></button>`).join('')||'<div class="empty">Sonuç yok</div>';
res.querySelectorAll('button').forEach(b=>b.onclick=()=>{const[k,p]=out[b.dataset.i];shut();go(A,p.split('/').filter(Boolean));cur().sel.add(k);render()})}).catch(e=>toast(e.message))};inp.focus()};
term=()=>{const cwd=join(cur().p);const f=full('Terminal',[],'<div class="mono" id="out" style="white-space:pre-wrap"></div><form style="display:flex;padding:8px;font-family:monospace">$&nbsp;<input style="flex:1" autocapitalize="off" autocomplete="off"></form>');
$('#out').textContent=cwd+' içinde sh. Her komut ayrı çalışır (cd kalıcı değildir).\n';const inp=f.querySelector('input');
f.querySelector('form').onsubmit=e=>{e.preventDefault();const c=inp.value.trim();if(!c)return;inp.value='';call('shell',{command:c,path:cwd}).then(r=>{const o=$('#out');if(o){o.textContent+='$ '+c+'\n'+r+'\n';$('#fbody').scrollTop=1e9}}).catch(x=>toast(x.message))};inp.focus()};

/* araçlar */
tools=keys=>{const d=node(cur().p),p=[...cur().p],one=keys.length===1&&d.ch[keys[0]].t!=='d'?keys[0]:null,n=one&&d.ch[one];
const pw=(title,op)=>{const m=dlg(title,'<input class="fld" type="password" placeholder="Parola" aria-label="Parola">',[['İptal'],['Tamam',()=>{const password=m.querySelector('input').value;if(!password){toast('Parola gerekli');return false}act(()=>call(op,{path:child(p,one),password}),'Tamamlandı')}]])};
const list=[['Dosyayı böl',n&&n.size>1&&(()=>ask('Kaç parçaya bölünsün? (2-20)','2',v=>act(()=>call('split',{path:child(p,one),count:Math.min(20,Math.max(2,Math.floor(+v)||2))}),'Bölündü')))],
['Dosyaları birleştir',keys.length>1&&keys.every(k=>/\.\d{3}$/.test(k))&&(()=>act(()=>call('merge',{paths:keys.map(k=>child(p,k))}),'Birleştirildi'))],
['Dosyayı şifrele',n&&!/\.enc$/.test(one)&&(()=>pw('Dosyayı şifrele','encrypt'))],['Dosyanın şifresini çöz',n&&/\.enc$/.test(one)&&(()=>pw('Şifreyi çöz','decrypt'))],
['Dosya adlarını değiştir',keys.length>1&&(()=>batch(keys))],
['Dosya listesini dışa aktar',()=>{let x='dosya_listesi.txt',i=1;while(exists(p,x))x=`dosya_listesi (${i++}).txt`;const e=Android.save(child(p,x),keys.join('\n'));cur().sel.clear();render();toast(e||x+' oluşturuldu')}]];
const m=dlg('Araçlar',list.map(([t,fn],i)=>`<button class="rd" data-i="${i}" ${fn?'':'disabled'}><i></i>${t}</button>`).join(''),[]);
m.querySelectorAll('[data-i]').forEach(b=>b.onclick=()=>{close();list[b.dataset.i][1]()})};

/* APK */
apkInfo=(k,n)=>call('apk',{path:n.path}).then(a=>{const inside=[...cur().p,k];
dlg('',`<div class="apkh">${fico(k,n)}<div><b>${esc(a.name)}</b><span>${esc(a.ver)}</span></div></div>`+kv([['Paket ismi',a.pkg],['Sürüm kodu',a.code],['Dosya boyutu',mt(a.size)],['İmza (SHA-256)',a.signer],['Hedef SDK','API '+a.target],['Minimum SDK','API '+a.min]]),
[['İşlev',()=>{soon('APK araçları');return false}],['Göster',()=>go(A,inside)],['Kur',()=>Android.open(n.path,false)]]);$('#modal h3').remove()}).catch(e=>toast(e.message));
sign=()=>soon('APK imzalama');
appsView=()=>call('apps',{}).then(l=>{full('Yüklü Uygulamalar ('+l.length+')',[],l.map((a,i)=>`<button class="di" data-i="${i}"><div class="ic apk"><img src="/appicon?p=${q(a.pkg)}" alt="" loading="lazy"></div><div>${esc(a.name)}<small>${esc(a.pkg+' · '+a.ver)}</small></div></button>`).join(''));
$('#fbody').querySelectorAll('button').forEach(b=>b.onclick=()=>{const a=l[b.dataset.i];opts(a.name,[['APK yedeğini geçerli klasöre kopyala',()=>act(()=>call('transfer',{paths:[a.apk],to:join(cur().p),move:false}),'Kopyalandı: base.apk')]])})}).catch(e=>toast(e.message));

/* Android geri tuşu */
window.appBack=()=>{if($('#pop').style.display==='block'){HIDE();return true}if($('#modal').style.display==='flex'){close();return true}
const f=$('#full');if(f.style.display==='flex'){f.back?f.back():shut();return true}if($('#drawer').classList.contains('open')){drawer(false);return true}
if(cur().sel.size){cur().sel.clear();render();return true}if(cur().h.length){acts.back();return true}return false};

/* açılış: tema açık, yer imleri kalıcı */
cfg.sys=false;cfg.theme='light';applyTheme();
try{const s=JSON.parse(localStorage.getItem('dm-marks'));if(Array.isArray(s))marks.splice(0,marks.length,...s)}catch{}
const push0=marks.push.bind(marks);marks.push=(...a)=>{const r=push0(...a);try{localStorage.setItem('dm-marks',JSON.stringify(marks))}catch{}return r};
render();
if(!Android.allowed())dlg('İzin gerekli','<div style="padding:8px">Dosyaları görebilmek için "Tüm dosyalara erişim" iznini ver.</div>',[['Kapat'],['İzin ver',()=>Android.permission()]]);
})()}
