package at.nightwave.iptv;

import android.app.*;
import android.content.SharedPreferences;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.Arrays;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import android.util.Base64;

/** Device-local playback gate. Successful verification authorizes one action only. */
final class ChannelLock {
    private static final ExecutorService crypto=Executors.newSingleThreadExecutor();
    private final Activity host;
    private final SharedPreferences prefs;
    private AlertDialog prompt;
    ChannelLock(Activity activity){
        host=activity;
        prefs=host.getSharedPreferences("channel_protection",0);
    }
    private static String key(Content c,boolean group){
        // Playlist IDs can contain credentials. Never write those into preference keys.
        String value=group?c.group:c.key();
        try{
            byte[] digest=MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return (group?"group.":"id.")+Base64.encodeToString(digest,Base64.NO_WRAP);
        }catch(NoSuchAlgorithmException e){throw new IllegalStateException(e);}
    }
    boolean marked(Content c,boolean group){return prefs.getBoolean(key(c,group),false);}
    boolean locked(Content c){
        return c.kind==Content.Kind.LIVE && (marked(c,false)||marked(c,true));
    }
    void allow(Content c,Runnable play,Runnable cancel){
        if(!locked(c)){play.run();return;}
        ask(Labels.get(R.string.nw_locked_channel),null,false,play,cancel);
    }
    void toggle(Content c,boolean group,Runnable refresh){
        boolean remove=marked(c,group);
        Runnable save=()->{
            prefs.edit().putBoolean(key(c,group),!remove).apply();
            refresh.run();
        };
        if(!prefs.contains("hash"))create(save);
        else ask(remove?Labels.get(R.string.nw_unlock):Labels.get(R.string.nw_lock),null,false,save,()->{});
    }
    void manage(Runnable refresh){
        if(!prefs.contains("hash")){create(refresh);return;}
        ask(Labels.get(R.string.nw_channel_lock),null,false,()->new AlertDialog.Builder(host)
            .setTitle(Labels.get(R.string.nw_channel_lock))
            .setItems(new String[]{Labels.get(R.string.nw_change_pin),Labels.get(R.string.nw_remove_all_locks_and_pin)},(d,i)->{
                if(i==0)create(refresh);
                else new AlertDialog.Builder(host).setTitle(Labels.get(R.string.nw_remove_all_channel_locks))
                    .setNegativeButton(Labels.get(R.string.nw_cancel),null).setPositiveButton(Labels.get(R.string.nw_remove),(dialog,w)->{
                        prefs.edit().clear().apply();refresh.run();
                    }).show();
            }).show(),()->{});
    }
    private void create(Runnable done){
        ask(Labels.get(R.string.nw_new_pin_4_to_8_digits),null,true,done,()->{});
    }
    void dismiss(){if(prompt!=null)prompt.dismiss();}
    private static byte[] derive(char[] pin,byte[] salt)throws Exception{
        PBEKeySpec spec=new PBEKeySpec(pin,salt,600000,256);
        try{return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();}
        finally{spec.clearPassword();}
    }
    private void ask(String title,char[] confirm,boolean setting,Runnable yes,Runnable cancel){
        if(prompt!=null && prompt.isShowing())return;
        EditText field=new EditText(host);
        field.setInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(8)});
        field.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        field.setSaveEnabled(false);field.setGravity(Gravity.CENTER);field.setTextSize(24);
        field.setHint("PIN");
        AlertDialog.Builder builder=new AlertDialog.Builder(host).setTitle(title).setView(field)
            .setPositiveButton("OK",null).setNegativeButton(Labels.get(R.string.nw_cancel),(d,w)->cancel.run())
            .setOnCancelListener(d->cancel.run());
        if(setting && confirm==null)builder.setMessage(Labels.get(R.string.nw_this_pin_applies_to_all_locked_channels));
        AlertDialog dialog=builder.create();prompt=dialog;
        dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        dialog.setOnDismissListener(d->{
            if(confirm!=null)Arrays.fill(confirm,'\0');
            field.setText("");
            if(prompt==dialog)prompt=null;
        });
        dialog.show();
        Button ok=dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        ok.setOnClickListener(v->{
            long wait=prefs.getLong("blocked",0)-System.currentTimeMillis();
            if(wait>0){field.setError(Labels.get(R.string.nw_wait)+(wait/1000+1)+Labels.get(R.string.nw_seconds));return;}
            int n=field.length();
            if(n<4){field.setError(Labels.get(R.string.nw_at_least_four_digits));return;}
            char[] pin=new char[n];field.getText().getChars(0,n,pin,0);field.setText("");
            if(setting && confirm==null){
                dialog.dismiss();ask(Labels.get(R.string.nw_confirm_pin),pin,true,yes,cancel);return;
            }
            if(setting && !Arrays.equals(pin,confirm)){
                Arrays.fill(pin,'\0');field.setError(Labels.get(R.string.nw_pin_mismatch));return;
            }
            ok.setEnabled(false);field.setEnabled(false);
            crypto.execute(()->{
                try{
                    byte[] salt;
                    if(setting){salt=new byte[16];new SecureRandom().nextBytes(salt);}
                    else salt=Base64.decode(prefs.getString("salt",""),Base64.NO_WRAP);
                    byte[] digest=derive(pin,salt);
                    boolean valid=setting || MessageDigest.isEqual(digest,Base64.decode(prefs.getString("hash",""),Base64.NO_WRAP));
                    host.runOnUiThread(()->{
                        if(!dialog.isShowing() || host.isFinishing() || host.isDestroyed())return;
                        if(valid){
                            SharedPreferences.Editor edit=prefs.edit().remove("attempts").remove("blocked");
                            if(setting)edit.putString("salt",Base64.encodeToString(salt,Base64.NO_WRAP))
                                .putString("hash",Base64.encodeToString(digest,Base64.NO_WRAP));
                            edit.apply();dialog.dismiss();yes.run();
                        }else{
                            int count=prefs.getInt("attempts",0)+1;
                            boolean block=count>=5;
                            prefs.edit().putInt("attempts",block?0:count).putLong("blocked",block?System.currentTimeMillis()+30000:0).apply();
                            ok.setEnabled(true);field.setEnabled(true);field.requestFocus();
                            field.setError(block?Labels.get(R.string.nw_locked_for_30_seconds):Labels.get(R.string.nw_wrong_pin));
                        }
                    });
                }catch(Exception e){
                    host.runOnUiThread(()->{
                        if(dialog.isShowing()){
                            dialog.cancel();Toast.makeText(host,Labels.get(R.string.nw_pin_verification_unavailable),Toast.LENGTH_LONG).show();
                        }
                    });
                }finally{Arrays.fill(pin,'\0');}
            });
        });
        field.setOnEditorActionListener((v,action,event)->{if(ok.isEnabled())ok.performClick();return true;});
        field.requestFocus();
        dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
    }
}
