package org.empathy.gram;

import java.security.GeneralSecurityException;
import java.util.Arrays;
import static java.nio.charset.StandardCharsets.UTF_8;

public class BridgeTest {
    public static void main(String[] args)throws Exception{
        byte[] alice=Box.identity(),bob=Box.identity(),third=Box.identity();
        String id=Box.id();
        for(String kind:new String[]{"text","file","ask","history","missing"}){
            byte[] data=kind.equals("file")?Box.rand(1048576):"آزمون همدلی 🌸".getBytes(UTF_8);
            byte[] sealed=Box.packet(true,alice,Box.pub(bob),"alice","bob",kind,id,data);
            if(!Arrays.equals(data,Box.packet(false,bob,Box.pub(alice),"alice","bob",kind,id,sealed)))throw new AssertionError();
            try{Box.packet(false,third,Box.pub(alice),"alice","bob",kind,id,sealed);throw new AssertionError();}
            catch(GeneralSecurityException expected){}
            sealed[15]^=1;
            try{Box.packet(false,bob,Box.pub(alice),"alice","bob",kind,id,sealed);throw new AssertionError();}
            catch(GeneralSecurityException expected){}
        }
        System.out.println("Java/Rust JNI verified: five packet types, wrong key and tampering.");
    }
}
