package com.jk.modelypilot;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import java.security.KeyStore;
import java.nio.charset.StandardCharsets;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** Device-only encrypted storage. Never log or back up OAuth credentials. */
public final class TeslaVault {
    private static final String KEY_ALIAS="jk_modely_teslemetry_v4";
    private static final String STORE="jk_vehicle_auth_v4";
    private TeslaVault(){}
    private static SecretKey key() throws Exception {
        KeyStore ks=KeyStore.getInstance("AndroidKeyStore"); ks.load(null);
        if(!ks.containsAlias(KEY_ALIAS)){
            KeyGenerator g=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
            g.init(new KeyGenParameterSpec.Builder(KEY_ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
            g.generateKey();
        }
        return ((KeyStore.SecretKeyEntry)ks.getEntry(KEY_ALIAS,null)).getSecretKey();
    }
    public static void put(Context ctx,String name,String value) throws Exception{
        SharedPreferences p=ctx.getSharedPreferences(STORE,Context.MODE_PRIVATE);
        if(value==null || value.isEmpty()){p.edit().remove(name).commit();return;}
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.ENCRYPT_MODE,key());
        String sealed=Base64.encodeToString(cipher.getIV(),Base64.NO_WRAP)+":"+
                Base64.encodeToString(cipher.doFinal(value.getBytes(StandardCharsets.UTF_8)),Base64.NO_WRAP);
        if(!p.edit().putString(name,sealed).commit())throw new IllegalStateException("저장 실패");
    }
    public static String get(Context ctx,String name){
        try{
            String encoded=ctx.getSharedPreferences(STORE,Context.MODE_PRIVATE).getString(name,"");
            if(encoded.isEmpty())return "";
            String[] parts=encoded.split(":",2);if(parts.length!=2)return "";
            Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE,key(),new GCMParameterSpec(128,Base64.decode(parts[0],Base64.NO_WRAP)));
            return new String(cipher.doFinal(Base64.decode(parts[1],Base64.NO_WRAP)),StandardCharsets.UTF_8);
        }catch(Exception ex){return "";}
    }
    public static void clear(Context ctx){
        ctx.getSharedPreferences(STORE,Context.MODE_PRIVATE).edit().clear().commit();
    }
}