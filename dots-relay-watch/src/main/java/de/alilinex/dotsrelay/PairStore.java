package de.alilinex.dotsrelay;
import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** The relay bearer token never enters logs or plaintext preferences. */
final class PairStore {
    private static final String ALIAS="chatgpt_dots_relay_v1";
    static final class Config {
        final String base,token;
        Config(String base,String token){this.base=base;this.token=token;}
    }
    private static SharedPreferences prefs(Context c){return c.getSharedPreferences("relay_pair",Context.MODE_PRIVATE);}
    private static SecretKey key() throws Exception {
        KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);
        if(ks.containsAlias(ALIAS))return (SecretKey)ks.getKey(ALIAS,null);
        KeyGenerator kg=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
        kg.init(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256).build());
        return kg.generateKey();
    }
    static String savedBase(Context c){return prefs(c).getString("base","");}
    static synchronized boolean save(Context c,String base,String token){
        if(RelayProtocol.base(base).isEmpty()||!RelayProtocol.token(token))return false;
        try{
            Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.ENCRYPT_MODE,key());
            cipher.updateAAD(base.getBytes(StandardCharsets.UTF_8));
            byte[] encrypted=cipher.doFinal(token.getBytes(StandardCharsets.UTF_8));
            return prefs(c).edit().putString("base",base).putString("iv",Base64.encodeToString(cipher.getIV(),Base64.NO_WRAP))
                .putString("cipher",Base64.encodeToString(encrypted,Base64.NO_WRAP)).commit();
        }catch(Exception e){return false;}
    }
    static synchronized Config load(Context c){
        try{
            SharedPreferences p=prefs(c);String base=RelayProtocol.base(p.getString("base",""));
            if(base.isEmpty()||!p.contains("cipher")||!p.contains("iv"))return null;
            Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE,key(),new GCMParameterSpec(128,Base64.decode(p.getString("iv",""),Base64.NO_WRAP)));
            cipher.updateAAD(base.getBytes(StandardCharsets.UTF_8));
            String token=new String(cipher.doFinal(Base64.decode(p.getString("cipher",""),Base64.NO_WRAP)),StandardCharsets.UTF_8);
            return RelayProtocol.token(token)?new Config(base,token):null;
        }catch(Exception e){return null;}
    }
    static synchronized void clear(Context c){prefs(c).edit().clear().commit();}
}
