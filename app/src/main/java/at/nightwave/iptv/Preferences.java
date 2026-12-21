package at.nightwave.iptv;

import android.app.*;
import android.content.*;
import java.util.*;

final class Preferences {
    static void http(MainActivity a,boolean enabled){
        new Store(a).p.edit().putBoolean("http",enabled).apply();
        Network.allowHttp=enabled;
    }
    static void privacy(MainActivity a){
        boolean allowed=Network.allowHttp;
        String address=new Store(a).p.contains("provider")?Labels.get(R.string.nw_account_saved):Labels.get(R.string.nw_no_account);
        Provider p=new Store(a).provider();
        if(p!=null)address=p.type==Provider.Type.M3U_FILE?Labels.get(R.string.nw_local_file):android.net.Uri.parse(p.address).getScheme().toUpperCase(Locale.ROOT);
        new AlertDialog.Builder(a).setTitle(Labels.get(R.string.nw_privacy)+address)
            .setItems(new String[]{Labels.get(R.string.nw_privacy_notice),allowed?Labels.get(R.string.nw_disable_http):Labels.get(R.string.nw_allow_http),Labels.get(R.string.nw_erase_all_app_data),Labels.get(R.string.nw_third_party_licenses)},(d,i)->{
                if(i==3)licenses(a);
                if(i==0)new AlertDialog.Builder(a).setTitle(Labels.get(R.string.nw_your_data))
                    .setMessage(Labels.get(R.string.nw_accounts_and_the_catalog_are_encrypted_on))
                    .setPositiveButton("OK",null).show();
                if(i==1)new AlertDialog.Builder(a).setTitle(allowed?Labels.get(R.string.nw_disable_http_alt):Labels.get(R.string.nw_enable_insecure_http))
                    .setMessage(Labels.get(R.string.nw_applies_to_all_accounts_streams_images_and))
                    .setPositiveButton(allowed?Labels.get(R.string.nw_disable):Labels.get(R.string.nw_allow_http_alt),(b,w)->{
                        if(Recorder.active!=null){a.toast(Labels.get(R.string.nw_stop_recording_first));return;}
                        http(a,!allowed);a.recreate();
                    }).setNegativeButton(Labels.get(R.string.nw_cancel),null).show();
                if(i==2)new AlertDialog.Builder(a).setTitle(Labels.get(R.string.nw_permanently_erase_all_local_data))
                    .setMessage(Labels.get(R.string.nw_all_providers_profiles_pin_favorites_settings_recordings))
                    .setPositiveButton(Labels.get(R.string.nw_delete_all),(b,w)->{
                        if(!a.getSystemService(ActivityManager.class).clearApplicationUserData())a.toast(Labels.get(R.string.nw_erase_in_android_settings));
                    }).setNegativeButton(Labels.get(R.string.nw_cancel),null).show();
            }).setNegativeButton(Labels.get(R.string.nw_back),null).show();
    }
    private static void licenses(MainActivity a){
        try(java.io.InputStream input=a.getAssets().open("licenses.txt")){
            String notice=new String(Network.read(input,512000),java.nio.charset.StandardCharsets.UTF_8);
            new AlertDialog.Builder(a).setTitle(Labels.get(R.string.nw_third_party_licenses)).setMessage(notice).setPositiveButton("OK",null).show();
        }catch(java.io.IOException unavailable){a.toast(Labels.get(R.string.nw_third_party_licenses));}
    }
    static void sources(MainActivity a){
        List<String> names=new ArrayList<>(),keys=new ArrayList<>();
        for(int i=1;i<=8;i++){
            String slot=i==1?"nightwave":"account"+i;
            boolean selected=slot.equals(Store.slot(a));
            boolean saved=a.getSharedPreferences(slot,0).contains("provider");
            if(!saved && !selected && names.contains(Labels.get(R.string.nw_set_up_another_provider)))continue;
            keys.add(slot);
            names.add(selected||saved?(selected?"✓  ":"")+Labels.get(R.string.nw_provider_alt)+i+(saved?"":Labels.get(R.string.nw_empty)):Labels.get(R.string.nw_set_up_another_provider));
        }
        new AlertDialog.Builder(a).setTitle(Labels.get(R.string.nw_switch_provider))
            .setItems(names.toArray(new String[0]),(d,n)->{
                if(keys.get(n).equals(Store.slot(a)))return;
                a.closePreview();a.device().edit().putString("slot",keys.get(n)).apply();
                a.recreate();
            }).setNegativeButton(Labels.get(R.string.nw_back),null).show();
    }
    private static String[] rows(){return new String[]{Labels.get(R.string.nw_online_sports_calendar_espn_and_thesportsdb),Labels.get(R.string.nw_sports_from_tv_guide),Labels.get(R.string.nw_recommendation),Labels.get(R.string.nw_continue_watching_alt),Labels.get(R.string.nw_favorites),Labels.get(R.string.nw_movies),Labels.get(R.string.nw_series)};}
    static boolean row(MainActivity a,int i){return a.device().getBoolean(i==0?"sports":"row"+i,true);}
    static void home(MainActivity a){
        String[] ROWS=rows();
        boolean[] check=new boolean[ROWS.length];
        for(int i=0;i<check.length;i++)check[i]=row(a,i);
        new AlertDialog.Builder(a).setTitle(Labels.get(R.string.nw_home_screen_sections))
            .setMultiChoiceItems(ROWS,check,(d,i,on)->check[i]=on)
            .setPositiveButton(Labels.get(R.string.nw_save),(d,w)->{
                SharedPreferences.Editor edit=a.device().edit();
                for(int i=0;i<check.length;i++)edit.putBoolean(i==0?"sports":"row"+i,check[i]);
                edit.apply();a.render();
            }).setNegativeButton(Labels.get(R.string.nw_cancel),null).show();
    }
}
