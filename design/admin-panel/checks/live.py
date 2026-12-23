import os, sys, json, threading, hashlib, time
from datetime import datetime, timedelta, timezone
R='/home/user/smartconvo/cloud'
sys.path[:0]=[R,R+'/tests']
import test_admin as T, uvicorn
env=T.env.__wrapped__ if hasattr(T.env,'__wrapped__') else T.env._get_wrapped_function()
wf=T.w.__wrapped__ if hasattr(T.w,'__wrapped__') else T.w._get_wrapped_function()
e=env(); w=wf(e); be=w['be']; db=be.db; now=datetime.now(timezone.utc)
from smartcloud.communities import access, config
F="Zoya Omkar Farhan Lakshmi Neha Uma Varun Jaya Arjun Harsh Kabir Meera".split(); L="Rao Iyer Singh Bose Mehta Naik Gupta".split(); P=["Mysuru","Pune","Hubli","Mumbai",""]
for i in range(80):
    c=P[i%5]; d={"name":f"{F[i%12]} {L[i%7]}","username":f"{F[i%12]}_{i}".lower(),"created_at":now-timedelta(days=i%40,hours=1),"space":{"a"*16:{"files":2,"pages":9}} if i%3 else {}}
    if c: d["registration"]={"first_name":F[i%12],"last_name":L[i%7],"city":c,"state":"Karnataka","country":"India","mobile":"+919845012367","email":f"p{i}@example.test","completed_at":now}
    db.collection("users").document(f"p{i:02d}").set(d)
db.collection("config").document("switches").set({"premium_gate":True}); config.invalidate()
be.write_blob("app/latest.json",json.dumps({"build":9,"version_name":"1.0","sha256":"a"*64,"path":"app/d.apk"}).encode(),"application/json")
for i in range(12):
    p=T.Person(e[0],e[1],f"inst{i}"); p.c("PUT","/me/came-by",{"code":"plain"})
    if i%4: print(p.c("PUT","/me/details",{"first_name":"Asha","last_name":"Rao","mobile":"9845012367","country":"India","state":"Karnataka","city":["","Hubli","Pune","Mysuru"][i%4]}).status_code)
db.collection("community_checks").document(w["cid"]).set({"role":"Principal","proof":"I run it","by":w["owner"].uid,"created_at":now})
for who in ("user","victim"):
    db.collection("users").document(w[who].uid).set({"community_access":{"on":True,"by":"x","at":now}},merge=True)
    r=w[who].c("POST","/reports",{"target":"publication","id":w["pid"],"reason":"spam","detail":"Looks wrong"}); print("report",r.status_code,r.text[:200])
json.dump({"boss":w["boss"].token,"mod":w["mod"].token,"email":w["boss"].email,"cid":w["cid"],"pid":w["pid"],"owner":w["owner"].uid,"victim":w["victim"].uid,"vmail":w["victim"].email},open("/tmp/srv/tok.json","w"))
from smartcloud.admin_app import app
db.collection("users").document(w["boss"].uid).set({"username":"boss_admin","name":"Boss Admin"},merge=True)
v=w["victim"]; db.collection("users").document(v.uid).set({"registration":{"first_name":"Asha","last_name":"Rao","city":"Hubli","state":"Karnataka","country":"India","mobile":"+919845012367","completed_at":now},"name":"Asha Rao","username":"asha.rao"},merge=True)
r=v.c("POST","/me/tick",{"say":"I write the science page of our paper.","proof":"https://example.test/asha"}); print("tick",r.status_code,r.text[:200])
print("ready",flush=True)
uvicorn.run(app,host="127.0.0.1",port=8081,log_level="info")
