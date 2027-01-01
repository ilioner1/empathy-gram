package org.empathy.gram;

import java.security.*;
import java.security.interfaces.*;
import java.security.spec.*;
import java.math.BigInteger;
import java.util.*;
import javax.crypto.*;
import javax.crypto.spec.*;
import static java.nio.charset.StandardCharsets.UTF_8;

final class Box {
    static final SecureRandom random=new SecureRandom();
    static final Base64.Encoder enc=Base64.getEncoder();
    static final Base64.Decoder dec=Base64.getDecoder();
    static { System.loadLibrary("egcore"); }
    private static native byte[] nativeCrypt(int mode,byte[] sk,byte[] pk,byte[] info,byte[] iv,byte[] data);
    static byte[] rand(int n){byte[] b=new byte[n]; random.nextBytes(b);return b;}
    static String id(){return hex(rand(16));}
    static String hex(byte[] b){StringBuilder t=new StringBuilder();for(byte v:b)t.append(String.format(Locale.ROOT,"%02x",v&255));return t.toString();}
    static String fp(String s)throws Exception{return hex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(UTF_8)));}
    static byte[] number(BigInteger n){
        byte[] b=n.toByteArray(),out=new byte[32]; int k=Math.min(32,b.length);
        System.arraycopy(b,b.length-k,out,32-k,k);return out;
    }
    static byte[] join(byte[]... args){
        int n=0;for(byte[] b:args)n+=b.length;byte[] result=new byte[n];int i=0;
        for(byte[] b:args){System.arraycopy(b,0,result,i,b.length);i+=b.length;}return result;
    }
    static byte[] identity()throws Exception{
        KeyPairGenerator gen=KeyPairGenerator.getInstance("EC");
        gen.initialize(new ECGenParameterSpec("secp256r1"));
        KeyPair pair=gen.generateKeyPair(); ECPoint w=((ECPublicKey)pair.getPublic()).getW();
        return join(number(((ECPrivateKey)pair.getPrivate()).getS()),new byte[]{4},number(w.getAffineX()),number(w.getAffineY()));
    }
    static String pub(byte[] pair){return enc.encodeToString(Arrays.copyOfRange(pair,32,97));}
    static byte[] wrap(boolean seal,SecretKey key,String context,byte[] input)throws Exception{
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
        if(seal)c.init(Cipher.ENCRYPT_MODE,key);
        else c.init(Cipher.DECRYPT_MODE,key,new GCMParameterSpec(128,input,0,12));
        c.updateAAD(context.getBytes(UTF_8));
        return seal?join(c.getIV(),c.doFinal(input)):c.doFinal(input,12,input.length-12);
    }
    static byte[] packet(boolean seal,byte[] pair,String peer,String from,String to,String kind,String id,byte[] input)throws Exception{
        byte[] secret=Arrays.copyOf(pair,32),publicKey=dec.decode(peer);
        byte[] ctx=("eg1|"+from+"|"+to+"|"+kind+"|"+id).getBytes(UTF_8);
        byte[] iv=seal?rand(12):Arrays.copyOf(input,12);
        byte[] data=seal?input:Arrays.copyOfRange(input,12,input.length);
        try{
            byte[] out=nativeCrypt(seal?1:2,secret,publicKey,ctx,iv,data);
            if(out==null)throw new GeneralSecurityException();
            return seal?join(iv,out):out;
        }finally{Arrays.fill(secret,(byte)0);}
    }
}
