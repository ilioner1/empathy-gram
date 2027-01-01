import com.android.apksig.ApkSigner;
import com.android.apksig.ApkVerifier;
import java.io.*;
import java.util.*;
import java.security.*;
import java.security.cert.X509Certificate;
public final class SignLocal {
    public static void main(String[] args) throws Exception {
        KeyStore store=KeyStore.getInstance("PKCS12");
        char[] pass=System.getenv("EG_SIGN_PASS").toCharArray();
        try(InputStream input=new FileInputStream(args[0])){store.load(input,pass);}
        PrivateKey key=(PrivateKey)store.getKey("empathy",pass);
        Arrays.fill(pass,'\0');
        X509Certificate cert=(X509Certificate)store.getCertificate("empathy");
        String hash=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(cert.getEncoded()));
        if(!hash.equalsIgnoreCase(args[3]))throw new SecurityException("Unexpected release key");
        var signer=new ApkSigner.SignerConfig.Builder("empathy",key,List.of(cert)).build();
        var output=new File(args[2]);
        new ApkSigner.Builder(List.of(signer)).setInputApk(new File(args[1])).setOutputApk(output)
            .setAlignmentPreserved(true).setLibraryPageAlignmentBytes(16384)
            .setV1SigningEnabled(false).setV2SigningEnabled(true).setV3SigningEnabled(true)
            .setV4SigningEnabled(false).build().sign();
        var result=new ApkVerifier.Builder(output).setMinCheckedPlatformVersion(24).build().verify();
        if(!result.isVerified()||!result.isVerifiedUsingV2Scheme()||!result.isVerifiedUsingV3Scheme()||
            !result.getSignerCertificates().equals(List.of(cert)))throw new SecurityException("Invalid signed APK: "+result.getErrors());
        System.out.println("Verified APK v2 + v3, signer SHA-256 "+hash);
    }
}