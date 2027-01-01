"""Black-box two-account integration test on ephemeral Linux tmpfs. No real users."""
import base64
import json
import os
import pty
import secrets
import subprocess
import tempfile
import time
import urllib.request

binary = "target/debug/empathy-gram" if os.environ.get("EG_ANDROID_INTEGRATION") == "1" else "target/release/empathy-gram"


def call(op, token=None, **args):
    req = urllib.request.Request("http://127.0.0.1:8787/v1",
                                 json.dumps(dict(op=op,token=token,**args)).encode(),
                                 {"Content-Type":"application/json"})
    with urllib.request.urlopen(req,timeout=8) as res:
        return json.load(res)


def wraps(token):
    return {d["id"]:base64.b64encode(secrets.token_bytes(60)).decode() for d in call("sync",token)["own"]}


def bind(creds):
    tok = call("login", api=6, proof=secrets.token_hex(32), **creds)["token"]
    pub = base64.b64encode(b"\x04"+secrets.token_bytes(64)).decode()
    assert not call("bind",tok,pub=pub)
    assert call("unlock",tok)["pub"] == pub
    return tok


with tempfile.TemporaryDirectory(dir="/dev/shm") as home:
    env = dict(os.environ, EG_DATA=home)
    reader, writer = pty.openpty()
    subprocess.run([binary,"init"], env=env,stdout=writer,check=True)
    os.close(writer)
    with os.fdopen(reader,"rb",buffering=0) as stream:
        admin = dict(user=stream.readline().decode().strip().split(" ",1)[1],
                     pass_tmp=stream.readline().decode().strip().split(" ",1)[1])
        admin["pass"] = admin.pop("pass_tmp")
    proc = subprocess.Popen([binary,"serve"],env=env)
    try:
        for n in range(100):
            try:
                assert call("sync") == {"error":"session"}
                break
            except OSError:
                time.sleep(.1)
        if os.environ.get("EG_ANDROID_INTEGRATION") == "1":
            with tempfile.NamedTemporaryFile(mode="w",dir=home,encoding="utf-8") as fixture:
                json.dump(admin, fixture)
                fixture.flush()
                subprocess.run(["gradle","--no-daemon","-p","android",":app:testDebugUnitTest"],check=True,
                               env=dict(os.environ, EG_TEST_CREDS=fixture.name))
            raise SystemExit(0)
        a = bind(admin)
        user = call("create",a,nick="Test")
        b = bind(user)
        # Reproduce the 0.4 schema inside the temporary fixture. Verify both passwords still work after an uninstall.
        import sqlite3
        proc.terminate()
        proc.wait(timeout=10)
        before=sqlite3.connect(os.path.join(home,"eg.sqlite"))
        assert before.execute("SELECT COUNT(*) FROM handles").fetchone()==(0,)
        before.execute("DROP TABLE handles")
        before.execute("DROP TABLE wrapped_keys")
        before.execute("DROP TABLE device_keys")
        before.execute("UPDATE devices SET primary_device=1")
        assert before.execute("SELECT COUNT(*) FROM users WHERE pub IS NOT NULL").fetchone()==(2,)
        before.commit()
        before.close()
        proc=subprocess.Popen([binary,"serve"],env=env)
        for attempt in range(100):
            try:
                assert call("unlock",a)=={"error":"session"}
                a=bind(admin)
                b=bind(user)
                assert call("unlock",a)["master"] is True
                assert call("sync",b)["handle"]==""
                break
            except OSError:
                time.sleep(.1)
        else:
            raise RuntimeError("upgrade test relay failed to start")
        print("0.4 migration: master and user re-enrolled after uninstall, without prior phone or pairing code")
        assert call("handle",a,handle="@Alice_23")=={"handle":"alice_23"}
        assert call("handle",b,handle="alice_23")=={"error":"taken"}
        for bad in ["@", "124z", "a" * 33, "a b!", "ADMIN", "xx"]:
            assert call("handle",b,handle=bad)=={"error":"invalid_handle"}
        assert call("handle",b,handle="Bobby")=={"handle":"bobby"}
        assert call("handle",b,handle="ALICE_23")=={"error":"taken"}
        assert call("sync",b)["handle"]=="bobby"
        assert call("sync",b)["users"][0]["handle"]=="alice_23"
        assert call("handle",a,handle="new_name")=={"handle":"new_name"}
        assert call("handle",b,handle="")=={"handle":""}
        assert call("handle",b,handle="Alice_23")=={"handle":"alice_23"}
        assert call("create",b,nick="forbidden") == {"error":"denied"}
        for kind in ["text","file","ask","history","missing"]:
            mid = secrets.token_hex(16)
            data = base64.b64encode(secrets.token_bytes(128)).decode()
            assert not call("send",a,target=user["user"],kind=kind,id=mid,body=data,wraps=wraps(b))
            assert call("fetch",a,id=mid)=={"error":"gone"}
            assert call("sync",b)["mail"][0]["id"]==mid
            assert call("fetch",b,id=mid)["body"]==data
            assert not call("ack",b,id=mid)
            assert not call("sync",b)["mail"]
            assert call("fetch",b,id=mid)=={"error":"gone"}
            assert not os.listdir(os.path.join(home,"media"))
        import hashlib
        digest=lambda s:hashlib.sha256(s.encode()).hexdigest()
        proof=secrets.token_hex(32)
        wrong={**user,"pass":"wrong"}
        assert call("login",api=6,proof=proof,**wrong)=={"error":"auth"}
        b2=call("login",api=6,proof=proof,**user)["token"]
        assert call("unlock",b2)["pub"]==""
        assert not call("bind",b2,pub=base64.b64encode(b"\x04"+secrets.token_bytes(64)).decode())
        assert len(wraps(b))==2
        assert call("link",b2)=={"error":"denied"}
        wake=call("watch",b2)["wake"]
        assert call("sync",wake)=={"error":"session"}
        for kind in ["text","rtc","file"]:
            mid=secrets.token_hex(16)
            assert not call("send",a,target=user["user"],kind=kind,id=mid,body=data,wraps=wraps(b))
            assert call("poll",wake=wake)["call"]==(kind=="rtc")
            assert not call("ack",b,id=mid)
            assert call("fetch",b,id=mid)=={"error":"gone"}
            assert call("fetch",b2,id=mid)["body"]==data
            assert not call("ack",b2,id=mid)
        assert not call("revoke",b,id=digest(proof))
        assert call("unlock",b2)=={"error":"session"}
        assert call("poll",wake=wake)=={"error":"session"}
        assert len(wraps(b))==1
        assert call("login",proof=proof,**user)=={"error":"upgrade"}
        fresh=bind(admin)
        assert call("unlock",fresh)["master"]
        assert len(wraps(fresh))==2
        assert not call("revoke",fresh,id=call("unlock",a)["device"])
        assert call("unlock",a)=={"error":"session"}
        a=fresh
        room="r:"+secrets.token_hex(16)
        members=[admin["user"],user["user"]]
        group=lambda tok,act,rev,**kw:call("group",tok,action=act,room=room,revision=rev,**kw)
        assert group(a,"create",0,users=members,name="Group")["room"]["revision"]==1
        assert group(b,"promote",1,target=user["user"])=={"error":"denied"}
        assert group(a,"promote",1,target=user["user"])["room"]["revision"]==2
        assert group(b,"rename",2,name="Updated")["room"]["revision"]==3
        assert group(a,"demote",3,target=user["user"])["room"]["revision"]==4
        assert group(a,"mute",4,target=user["user"])["room"]["revision"]==5
        assert call("send",b,target=admin["user"],kind="text",id=secrets.token_hex(16),body=data,room=room,revision=5)=={"error":"stale"}
        assert group(a,"remove",5,target=user["user"])["room"]["revision"]==6
        assert not call("sync",b)["rooms"]
        assert group(a,"add",6,target=user["user"])["room"]["revision"]==7
        assert not group(b,"leave",7)
        assert not group(a,"delete",8)
        for mode,expected in [("hours","temporary"),("days","temporary"),("forever","permanent")]:
            assert "until" in call("ban",a,target=user["user"],mode=mode,amount=1)
            assert call("unlock",b)=={"error":expected}
        call("ban",a,target=user["user"],mode="lift")
        assert "users" in call("sync",b)
        for _ in range(5):
            latest=bind(user)
        assert len(call("devices",latest)["list"])==4
        assert call("unlock",b)=={"error":"session"}
        b=latest
        call("logout",b)
        assert call("sync",b)=={"error":"session"}
        print("Relay HTTP test passed: bootstrap, 2 logins, permissions, all 5 message types, ACK and bans.")
    finally:
        proc.terminate()
        proc.wait(timeout=10)
