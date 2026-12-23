// The backlog of hashtags, against the real server with emulators. Words come from a real post first.
module.exports=async({mk,go,ok,errs,K})=>{
const p=await mk(K.boss),m=async()=>(await p.innerText('#main')).replace(/\s+/g,' ');
const tags=()=>p.$$eval('.tg.on',L=>L.map(x=>x.innerText.replace(' ×','')));
await go(p,'post');
await p.getByLabel('Text',{exact:true}).fill('The kettle was on. The kettle sang, and the forests outside were wet with the monsoon.');
await p.getByLabel('Title').fill('A wet morning');await p.waitForTimeout(1500);
const t=await tags();console.log('picked',t.join(' '));ok('only from the list',!t.includes('#Kettle')&&t.includes('#Forests')&&t.at(-1)==='#Articles',t);
await p.fill('#post-tag','crick');await p.waitForTimeout(200);ok('search the whole list',(await m()).includes('#Cricket'),await m());
await p.screenshot({path:'/tmp/b-post.png'});
await p.click('.tg:has-text("#Cricket")');await p.fill('#post-tag','My College Fest');await p.keyboard.press('Enter');
ok('count',(await m()).includes(`${(await tags()).length}/7`),await m());
await p.click('#c-go');await p.waitForSelector('#toast:has-text("Posted")');
await go(p,'hashtags');await p.click('text=/^Backlog$/');await p.waitForTimeout(600);
let s=await m();ok('waiting',s.includes('#Kettle')&&s.includes('#MyCollegeFest')&&s.includes('Typed as a hashtag once'),s);
await p.screenshot({path:'/tmp/b-list.png'});
await p.click('.it:has-text("#Kettle") >> text=/^Ignore$/');await p.waitForSelector('#toast:has-text("Ignored")');await p.waitForTimeout(500);ok('ignored',!(await m()).includes('#Kettle'));
await p.click('.it:has-text("#MyCollegeFest") >> text=/^Add$/');await p.selectOption('#ask select','Everyday life');await p.screenshot({path:'/tmp/b-add.png'});await p.click('#ask >> text=/^Add$/');await p.waitForSelector('#toast:has-text("Added")');await p.waitForTimeout(500);ok('added',!(await m()).includes('#MyCollegeFest'),await m());
const q=await mk(K.mod,{viewport:{width:390,height:844}});await go(q,'hashtags');await q.click('text=/^Backlog$/');await q.click('text=/^Ignored$/');await q.waitForTimeout(500);
ok('moderator looks only',(await q.innerText('#main')).includes('#Kettle')&&!(await q.$('.acts button')));ok('no side scroll',await q.evaluate(()=>document.documentElement.scrollWidth<=innerWidth));await q.screenshot({path:'/tmp/b-phone.png'});
};
