const {chromium}=require('playwright'),fs=require('fs');const U='http://127.0.0.1:5198/';const K=JSON.parse(fs.readFileSync('/tmp/srv/tok.json'));
const stub=(t,e)=>`export const init=async()=>({});export const signIn=async()=>{};export const reauth=async()=>{};export const signOut=async()=>{};export const watch=cb=>{setTimeout(()=>cb({email:'${e}',displayName:'Boss'}),0);return()=>{}};export const headers=async()=>({Authorization:'Bearer ${t}'});export const refreshToken=async()=>{};`;
(async()=>{const b=await chromium.launch();const errs=[];
const mk=async(t,o={viewport:{width:1360,height:900}})=>{const p=await b.newPage(o);p.setDefaultTimeout(6000);await p.route(/src\/lib\/firebase\.ts/,r=>r.fulfill({contentType:'application/javascript',body:stub(t,'x')}));p.on('pageerror',e=>errs.push('PE '+e.message.slice(0,300)));p.on('console',m=>m.type()==='error'&&errs.push('CE '+m.text().slice(0,300)));p.on('response',async r=>{if(r.url().includes('/v1/')&&r.status()>=400)errs.push(r.status()+' '+r.request().method()+' '+r.url().split('/v1')[1]+' '+(await r.text().catch(()=>'')).slice(0,200)+' <- '+(r.request().postData()||'').slice(0,200))});await p.goto(U);await p.waitForSelector('#main h1');return p};
const go=async(p,h)=>{await p.evaluate(h=>location.hash=h,h);await p.waitForLoadState('networkidle');await p.waitForTimeout(500)};
const ok=(n,c,x='')=>console.log(c?'ok  ':'FAIL',n,c?'':String(x).slice(0,600));

await require(process.argv[2])({mk,go,ok,errs,K});
console.log([...new Set(errs)].join('\n')||'no errors');await b.close()})().catch(e=>{console.log(String(e).slice(0,900));process.exit(1)})
