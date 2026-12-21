package at.nightwave.iptv;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import org.json.JSONObject;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;
import java.security.*;
import java.nio.charset.StandardCharsets;

final class Store {
    private static final String ALIAS="NightWaveProviderKey";
    final SharedPreferences p;
    private final String scope;
    Store(Context c) {
        p=c.getSharedPreferences(slot(c),Context.MODE_PRIVATE);
        migrate(p);
        String id=c.getSharedPreferences("profiles",0).getString("active","main");
        scope=id.equals("main")?"":"user."+id+".";
    }
    static String slot(Context c){return c.getSharedPreferences("device",0).getString("slot","nightwave");}
    static void migrate(SharedPreferences preferences){
        if(preferences.getBoolean("historyV2",false))return;
        SharedPreferences.Editor change=preferences.edit();
        preferences.getAll().forEach((name,value)->{
            if((name.startsWith("recent_")||name.contains(".recent_")) && value instanceof String)
                change.putString(name,hash((String)value));
        });
        change.putBoolean("historyV2",true).apply();
    }
    private static synchronized SecretKey key() throws Exception {
        KeyStore ks=KeyStore.getInstance("AndroidKeyStore"); ks.load(null);
        if(ks.containsAlias(ALIAS)) return (SecretKey)ks.getKey(ALIAS,null);
        KeyGenerator kg=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
        kg.init(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
        return kg.generateKey();
    }
    String seal(String value) throws Exception {
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.ENCRYPT_MODE,key());
        byte[] data=c.doFinal(value.getBytes(StandardCharsets.UTF_8));
        String iv=Base64.encodeToString(c.getIV(),Base64.NO_WRAP);
        String enc=Base64.encodeToString(data,Base64.NO_WRAP);
        return iv+":"+enc;
    }
    String unseal(String value)throws Exception{
        String[] parts=value.split(":");
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE,key(),new GCMParameterSpec(128,Base64.decode(parts[0],Base64.DEFAULT)));
        return new String(cipher.doFinal(Base64.decode(parts[1],Base64.DEFAULT)),StandardCharsets.UTF_8);
    }
    void saveProvider(Provider provider,boolean reset) throws Exception {
        String sealed=seal(provider.json().toString());
        SharedPreferences.Editor editor=p.edit();
        if(reset) editor.clear();
        editor.putBoolean("historyV2",true);
        if(!editor.putString("provider",sealed).commit()) throw new IllegalStateException("Zugang konnte nicht gespeichert werden.");
    }
    Provider provider() {
        try {
            return Provider.from(new JSONObject(unseal(p.getString("provider",""))));
        } catch(Exception e) { return null; }
    }
    void clearProvider() { p.edit().clear().apply(); }
    static String hash(String s) {
        try { byte[] b=MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)); char[] out=new char[b.length*2];String hex="0123456789abcdef";for(int i=0;i<b.length;i++){out[i*2]=hex.charAt((b[i]&255)>>>4);out[i*2+1]=hex.charAt(b[i]&15);}return new String(out); }
        catch(Exception ignored) { return Integer.toHexString(s.hashCode()); }
    }
    String key(String prefix,String id) { return scope+prefix+hash(id); }
    boolean hasFavorites() { for(java.util.Map.Entry<String,?> entry:p.getAll().entrySet())if(entry.getKey().startsWith(scope+"fav_")&&Boolean.TRUE.equals(entry.getValue()))return true;return false; }
    boolean hasProgress() { for(java.util.Map.Entry<String,?> entry:p.getAll().entrySet()){String k=entry.getKey();if(k.startsWith(scope+"pos_")&&entry.getValue() instanceof Long&&(Long)entry.getValue()>0)return true;if(k.startsWith(scope+"series_")&&Boolean.TRUE.equals(entry.getValue()))return true;}return false;}
    boolean favorite(String id) { return p.getBoolean(key("fav_",id),false); }
    void favorite(String id,boolean yes) { p.edit().putBoolean(key("fav_",id),yes).apply(); }
    boolean seriesProgress(String id) { return p.getBoolean(key("series_",id),false); }
    void seriesProgress(String id,boolean yes) { p.edit().putBoolean(key("series_",id),yes).apply(); }
    void lastEpisode(String series,String episode){
        p.edit().putString(key("recent_",series),hash(episode)).apply();
    }
    int resumeEpisode(String series,java.util.List<Content> episodes){
        String last=p.getString(key("recent_",series),"");
        int fallback=-1;
        for(int i=0;i<episodes.size();i++){
            String id=episodes.get(i).key();
            if(position(id)>0){
                if(hash(id).equals(last))return i;
                if(fallback<0)fallback=i;
            }
        }
        return fallback;
    }
    long position(String id) { return p.getLong(key("pos_",id),0); }
    long duration(String id) { return p.getLong(key("dur_",id),0); }
    void progress(String id,long position,long duration) {
        if(duration<=0) return;
        long value=(position>=duration-10000 || position<=3000)?0:position;
        p.edit().putLong(key("pos_",id),value).putLong(key("dur_",id),duration).apply();
    }
}
