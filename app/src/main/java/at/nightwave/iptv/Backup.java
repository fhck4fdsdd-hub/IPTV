package at.nightwave.iptv;

import android.app.*;
import android.content.*;
import android.widget.*;
import android.view.WindowManager;
import android.text.InputType;
import java.io.*;
import java.util.*;
import java.security.SecureRandom;
import javax.crypto.*;
import javax.crypto.spec.*;
import java.nio.charset.StandardCharsets;
import org.json.*;

final class Backup {
    private static final int EXPORT=251,IMPORT=252;
    static void menu(MainActivity a){
        new AlertDialog.Builder(a).setTitle(Labels.get(R.string.nw_encrypted_backup))
            .setMessage(Labels.get(R.string.nw_profiles_playback_preferences_favorites_and_progress_for))
            .setPositiveButton("Export",(d,w)->pick(a,EXPORT)).setNeutralButton("Import",(d,w)->pick(a,IMPORT))
            .setNegativeButton(Labels.get(R.string.nw_back),null).show();
    }
    private static void pick(MainActivity a,int mode){
        Intent i=new Intent(mode==EXPORT?Intent.ACTION_CREATE_DOCUMENT:Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE).setType("application/octet-stream");
        if(mode==EXPORT)i.putExtra(Intent.EXTRA_TITLE,"NightWave.nwb");
        try{a.startActivityForResult(i,mode);}catch(Exception e){a.toast(Labels.get(R.string.nw_no_file_picker_available));}
    }
    static boolean result(MainActivity a,int mode,int code,Intent data){
        if(mode!=EXPORT&&mode!=IMPORT)return false;
        if(code!=Activity.RESULT_OK||data==null||data.getData()==null)return true;
        EditText password=a.field(Labels.get(R.string.nw_at_least_12_characters),"",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
        AlertDialog prompt=new AlertDialog.Builder(a).setTitle(Labels.get(R.string.nw_backup_password)).setView(password)
            .setNegativeButton(Labels.get(R.string.nw_cancel),null).setPositiveButton(mode==EXPORT?Labels.get(R.string.nw_back_up):Labels.get(R.string.nw_import),null).create();
        prompt.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        prompt.show();
        prompt.getButton(-1).setOnClickListener(v->{
            if(password.length()<12){password.setError(Labels.get(R.string.nw_at_least_12_characters));return;}
            char[] secret=new char[password.length()];password.getText().getChars(0,secret.length,secret,0);
            password.setText("");prompt.dismiss();
            SharedPreferences[] prefs={a.getSharedPreferences("profiles",0),a.getSharedPreferences("video",0),new Store(a).p};
            new Thread(()->{
                try{
                    if(mode==EXPORT){
                        JSONArray all=new JSONArray();
                        for(int i=0;i<3;i++){
                            JSONObject obj=new JSONObject();
                            for(Map.Entry<String,?> entry:prefs[i].getAll().entrySet())
                                if(valid(i,entry.getKey(),entry.getValue()))obj.put(entry.getKey(),entry.getValue());
                            all.put(obj);
                        }
                        byte[] bytes=all.toString().getBytes(StandardCharsets.UTF_8);
                        if(bytes.length>8000000)throw new IOException();
                        byte[] encrypted=crypt(true,secret,bytes);
                        try(OutputStream out=a.getContentResolver().openOutputStream(data.getData(),"wt")){out.write(encrypted);}
                    }else{
                        byte[] bytes;
                        try(InputStream in=a.getContentResolver().openInputStream(data.getData())){bytes=Network.read(in,8100000);}
                        JSONArray all=new JSONArray(new String(crypt(false,secret,bytes),StandardCharsets.UTF_8));
                        List<SharedPreferences.Editor> edits=new ArrayList<>();
                        for(int i=0;i<3;i++){
                            SharedPreferences.Editor edit=prefs[i].edit();edits.add(edit);
                            JSONObject obj=all.getJSONObject(i);
                            for(Iterator<String> it=obj.keys();it.hasNext();){
                                String k=it.next();Object value=obj.get(k);
                                if(!valid(i,k,value))throw new IOException();
                                if(value instanceof String)edit.putString(k,(String)value);
                                else if(value instanceof Boolean)edit.putBoolean(k,(Boolean)value);
                                else if(i==1)edit.putInt(k,obj.getInt(k));
                                else edit.putLong(k,obj.getLong(k));
                            }
                        }
                        for(SharedPreferences.Editor edit:edits)if(!edit.commit())throw new IOException();
                    }
                    a.runOnUiThread(()->{if(!a.isDestroyed()){a.toast(Labels.get(R.string.nw_backup_operation_successful));if(mode==IMPORT)a.recreate();}});
                }catch(Exception e){a.runOnUiThread(()->a.toast(Labels.get(R.string.nw_check_the_file_or_password)));}
                finally{Arrays.fill(secret,'\0');}
            },"NightWave-Backup").start();
        });
        return true;
    }
    static boolean valid(int group,String k,Object value){
        if(group==0)return k.matches("active|name[.][a-zA-Z0-9-]{1,48}")&&value instanceof String&&value.toString().length()<=48;
        if(group==1){
            if(k.equals("autoNext"))return value instanceof Boolean;
            int max=k.equals("buffer")?2:k.equals("audio")?6:k.equals("captions")?7:k.matches("size|color")?2:-1;
            return value instanceof Integer&&(int)value>=0&&(int)value<=max;
        }
        String id=k.replaceFirst("^user[.][a-zA-Z0-9-]{1,48}[.]","");
        if(id.matches("(fav|series)_[a-f0-9]{64}"))return value instanceof Boolean;
        if(id.matches("recent_[a-f0-9]{64}"))return value instanceof String&&value.toString().matches("[a-f0-9]{64}");
        return id.matches("(pos|dur|introFrom|introTo|creditsLeft)_[a-f0-9]{64}")&&(value instanceof Long||value instanceof Integer);
    }
    static byte[] crypt(boolean write,char[] pass,byte[] data)throws Exception{
        byte[] header=new byte[32];SecureRandom rng=new SecureRandom();
        if(write){rng.nextBytes(header);System.arraycopy(new byte[]{78,87,66,1},0,header,0,4);}
        else{
            if(data.length<48||data[0]!=78||data[1]!=87||data[2]!=66||data[3]!=1)throw new IOException();
            System.arraycopy(data,0,header,0,32);
        }
        PBEKeySpec spec=new PBEKeySpec(pass,Arrays.copyOfRange(header,4,20),600000,256);
        byte[] key=SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
        spec.clearPassword();
        try{
            Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
            c.init(write?Cipher.ENCRYPT_MODE:Cipher.DECRYPT_MODE,new SecretKeySpec(key,"AES"),new GCMParameterSpec(128,header,20,12));
            c.updateAAD(header);
            if(!write)return c.doFinal(data,32,data.length-32);
            ByteArrayOutputStream out=new ByteArrayOutputStream();out.write(header);out.write(c.doFinal(data));return out.toByteArray();
        }finally{Arrays.fill(key,(byte)0);}
    }
}
