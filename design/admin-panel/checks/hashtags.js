// Hashtags come from the content by themselves, against the real server with emulators.
module.exports=async({mk,go,ok,errs,K})=>{
const p=await mk(K.boss);
const tags=()=>p.$$eval('.tg.on',L=>L.map(x=>x.innerText.replace(' ×','')));
const settled=async()=>{await p.waitForTimeout(950);await p.waitForFunction(()=>!document.querySelector('#main').innerText.includes('Reading it'));await p.waitForTimeout(150);return tags()};
await go(p,'post');
await p.getByLabel('Text',{exact:true}).fill('Mangroves protect the coast. Fish hide in the mangrove roots. When a storm comes, mangroves slow the waves. In the monsoon the forests shelter birds and fish.');
let t=await settled();ok('article',t.includes('#Oceans')||t.length>1,t);console.log('article',t.join(' '));
await p.click(`.tg.on:has-text("${t[1]}")`);await p.fill('#post-tag','My Town');await p.keyboard.press('Enter');
await p.getByLabel('Title').fill('Our coast');const u=await settled();ok('taken out stays out, own stays',!u.includes(t[1])&&u.includes('#MyTown'),u);console.log('after',u.join(' '));
await p.screenshot({path:'/tmp/tags-article.png'});
await p.click('.kinds >> text=Code pin');t=await settled();ok('article picks gone',!t.includes('#Articles')&&t.includes('#MyTown'),t);
await p.click('.tg.on:has-text("MyTown")');
await p.fill('.pin textarea','<!doctype html><title>Orbit</title><h1>Solar system explorer</h1><p>Tap a planet to read about its gravity.</p><script>// Every planet keeps its distance\nconst d=["Jupiter has the most gravity"]</script>');
t=await settled();ok('pin',t[0]==='#Technology'&&t[1]==='#Code'&&t.length<=7&&t.some(x=>/planet/i.test(x)),t);console.log('pin',t.join(' '));
await p.click('.pbar >> text=Preview');await p.waitForSelector('.pin iframe');t=await settled();ok('same after preview',t[0]==='#Technology',t);console.log('previewed',t.join(' '));
await p.screenshot({path:'/tmp/tags-pin.png'});
await p.click('#c-go');await p.waitForSelector('#toast:has-text("Posted")');await p.waitForTimeout(700);t=await tags();ok('form is empty',!t.length,t);
ok('listed',(await p.innerText('#main')).includes('#Technology #Code'));
await p.click('.kinds >> text=File');
await p.setInputFiles('input[type=file]','/tmp/tags.docx');t=await settled();ok('word file',t.includes('#Flowers'),t);console.log('word',t.join(' '));
const q=await mk(K.boss,{viewport:{width:390,height:844}});await go(q,'post');await q.getByLabel('Text',{exact:true}).fill('Rice needs water. Farmers plant rice in June. The crop is ready in October. Farmers sell the crop.');await q.waitForTimeout(1500);await q.screenshot({path:'/tmp/tags-phone.png',fullPage:true});
ok('no side scroll',await q.evaluate(()=>document.documentElement.scrollWidth<=innerWidth));
};
