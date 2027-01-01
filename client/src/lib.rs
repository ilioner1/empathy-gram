//! The Android Keystore holds the outer wrapping key. Only unlocked
//! ephemeral process memory contains a private scalar or a traffic key.
use aes_gcm::{Aes256Gcm,Nonce,KeyInit,aead::{Aead,Payload}};
use p256::{SecretKey,PublicKey,ecdh::diffie_hellman};
use hkdf::Hkdf;
use sha2::Sha256;
use zeroize::Zeroizing;
use jni::{JNIEnv,objects::{JByteArray,JClass},sys::{jbyteArray,jint}};

fn crypt(mode:i32,sk:&[u8],pk:&[u8],context:&[u8],iv:&[u8],body:&[u8])->Option<Vec<u8>>{
    if iv.len()!=12 || context.is_empty() || pk.len()!=65 || pk[0]!=4{return None}
    let secret=SecretKey::from_slice(sk).ok()?;
    let peer=PublicKey::from_sec1_bytes(pk).ok()?;
    let shared=diffie_hellman(secret.to_nonzero_scalar(),peer.as_affine());
    let mut bytes=Zeroizing::new([0u8;32]);
    Hkdf::<Sha256>::new(Some(b"Empathy Gram v1"),shared.raw_secret_bytes())
        .expand(context,&mut *bytes).ok()?;
    let aes=Aes256Gcm::new_from_slice(&*bytes).ok()?;
    let input=Payload{msg:body,aad:context};
    match mode{
        1=>aes.encrypt(Nonce::from_slice(iv),input).ok(),
        2=>aes.decrypt(Nonce::from_slice(iv),input).ok(),_=>None,
    }
}
#[no_mangle]
pub extern "system" fn Java_org_empathy_gram_Box_nativeCrypt(
    env:JNIEnv,_class:JClass,mode:jint,sk:JByteArray,pk:JByteArray,ctx:JByteArray,iv:JByteArray,body:JByteArray
)->jbyteArray{
    let run=||->Option<jbyteArray>{
        let read=|v:&JByteArray|env.convert_byte_array(v).ok();
        let key=Zeroizing::new(read(&sk)?);
        let msg=Zeroizing::new(read(&body)?);
        let out=Zeroizing::new(crypt(mode,&key,&read(&pk)?,&read(&ctx)?,&read(&iv)?,&msg)?);
        Some(env.byte_array_from_slice(&out).ok()?.into_raw())
    };
    std::panic::catch_unwind(std::panic::AssertUnwindSafe(run)).ok().flatten().unwrap_or(std::ptr::null_mut())
}
#[cfg(test)]
mod tests{
    use super::*;
    use p256::elliptic_curve::sec1::ToEncodedPoint;
    #[test] fn cross_device(){
        let a=[1;32];let b=[2;32];let iv=[3;12];
        let pk=|s:&[u8]| SecretKey::from_slice(s).unwrap().public_key().to_encoded_point(false);
        let c=crypt(1,&a,pk(&b).as_bytes(),b"test",&iv,b"hello").unwrap();
        assert_eq!(crypt(2,&b,pk(&a).as_bytes(),b"test",&iv,&c).unwrap(),b"hello");
        assert!(crypt(2,&b,pk(&a).as_bytes(),b"other",&iv,&c).is_none());
        assert_eq!(c,vec![80,188,84,107,129,134,220,87,236,22,37,57,166,66,51,117,98,109,112,155,104]);
    }
}
