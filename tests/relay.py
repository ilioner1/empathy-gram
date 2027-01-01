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


def bind(creds):
    tok = call("login", **creds)["token"]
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
        assert call("create",b,nick="forbidden") == {"error":"denied"}
        for kind in ["text","file","ask","history","missing"]:
            mid = secrets.token_hex(16)
            data = base64.b64encode(secrets.token_bytes(128)).decode()
            assert not call("send",a,target=user["user"],kind=kind,id=mid,body=data)
            assert call("fetch",a,id=mid)=={"error":"gone"}
            assert call("sync",b)["mail"][0]["id"]==mid
            assert call("fetch",b,id=mid)["body"]==data
            assert not call("ack",b,id=mid)
            assert not call("sync",b)["mail"]
            assert call("fetch",b,id=mid)=={"error":"gone"}
            assert not os.listdir(os.path.join(home,"media"))
        for mode,expected in [("hours","temporary"),("days","temporary"),("forever","permanent")]:
            assert "until" in call("ban",a,target=user["user"],mode=mode,amount=1)
            assert call("unlock",b)=={"error":expected}
        call("ban",a,target=user["user"],mode="lift")
        assert "users" in call("sync",b)
        call("logout",b)
        assert call("sync",b)=={"error":"session"}
        print("Relay HTTP test passed: bootstrap, 2 logins, permissions, all 5 message types, ACK and bans.")
    finally:
        proc.terminate()
        proc.wait(timeout=10)
