package at.nightwave.iptv;

import android.app.*;
import android.content.*;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;
import java.util.*;

final class Profiles {
    private final MainActivity host;
    private final SharedPreferences prefs;
    private final Runnable done;
    private final Dialog dialog;
    Profiles(MainActivity host,boolean startup,Runnable done){
        this.host=host;this.done=done;
        prefs=host.getSharedPreferences("profiles",0);
        dialog=new Dialog(host,android.R.style.Theme_Material_NoActionBar_Fullscreen);
        dialog.setCanceledOnTouchOutside(false);
        dialog.setOnDismissListener(d->host.profilesClosed(this));
        if(startup){
            dialog.setCancelable(false);
            dialog.setOnKeyListener((d,key,event)->{
                if(key!=KeyEvent.KEYCODE_BACK)return false;
                if(event.getAction()==KeyEvent.ACTION_UP)host.confirmExit();
                return true;
            });
        }
    }
    static String current(Context c){
        SharedPreferences p=c.getSharedPreferences("profiles",0);
        return p.getString("name."+p.getString("active","main"),"Hauptprofil");
    }
    private List<String> ids(){
        List<String> result=new ArrayList<>();result.add("main");
        for(String key:prefs.getAll().keySet())if(key.startsWith("name.") && !key.equals("name.main"))result.add(key.substring(5));
        return result;
    }
    private void select(String id){
        prefs.edit().putString("active",id).apply();
        dialog.dismiss();done.run();
    }
    private void edit(String id){
        EditText name=host.field("Profilname",id==null?"":prefs.getString("name."+id,"Hauptprofil"),android.text.InputType.TYPE_CLASS_TEXT);
        name.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(20)});
        AlertDialog form=new AlertDialog.Builder(host).setTitle(id==null?"Profil erstellen":"Profil umbenennen")
            .setView(name).setNegativeButton("Abbrechen",null).setPositiveButton("Speichern",null).show();
        form.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            String value=name.getText().toString().trim();
            if(value.isEmpty()){name.setError("Bitte einen Namen eingeben");return;}
            for(String other:ids())if(!other.equals(id) && prefs.getString("name."+other,"Hauptprofil").equalsIgnoreCase(value)){
                name.setError("Name bereits vergeben");return;
            }
            String target=id==null?UUID.randomUUID().toString():id;
            prefs.edit().putString("name."+target,value).apply();
            form.dismiss();select(target);
        });
    }
    void dismiss(){dialog.dismiss();}
    void show(){
        ScrollView scroll=new ScrollView(host);scroll.setFillViewport(true);
        scroll.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{0xff183c50,Ui.BG,0xff271d4a}));
        LinearLayout stack=host.vertical();stack.setGravity(Gravity.CENTER);
        stack.setPadding(hostSize(16),hostSize(30),hostSize(16),hostSize(30));
        scroll.addView(stack);
        host.add(stack,host.text("Wer schaut gerade?",28,Ui.TEXT,true),-2,-2,8);
        TextView hint=host.text("Eigene Favoriten und eigener Wiedergabestand",15,Ui.TEXT2,false);
        hint.setGravity(Gravity.CENTER);host.add(stack,hint,-2,-2,24);
        String active=prefs.getString("active","main");
        View selected=null;
        int n=0;
        int columns=Math.max(1,Math.min(4,(host.getResources().getConfiguration().screenWidthDp-32)/150));
        LinearLayout row=null;
        for(String id:ids()){
            String label=prefs.getString("name."+id,"Hauptprofil");
            if(n%columns==0){
                row=host.horizontal();row.setGravity(Gravity.CENTER);host.add(stack,row,-2,-2,12);
            }
            LinearLayout t=host.vertical();t.setGravity(Gravity.CENTER);
            t.setTag("profile:"+id);t.setFocusable(true);t.setOnClickListener(v->select(id));
            t.setBackground(Ui.row(host,22));Ui.bindFocus(t,t,1.05f,hostSize(6));
            int tone=new int[]{0xff276887,0xff654b9e,0xff23756a,0xff914365}[n++%4];
            TextView avatar=host.text(label.substring(0,label.offsetByCodePoints(0,1)).toUpperCase(Locale.GERMAN),32,Ui.TEXT,true);
            avatar.setGravity(Gravity.CENTER);
            GradientDrawable tile=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{tone,Ui.SURFACE2});
            tile.setCornerRadius(hostSize(24));avatar.setBackground(tile);host.add(t,avatar,70,70,8);
            TextView name=host.text((active.equals(id)?"✓  ":"")+label,15,active.equals(id)?Ui.ACCENT:Ui.TEXT,true);
            name.setGravity(Gravity.CENTER);name.setSingleLine();name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            host.add(t,name,120,-2,0);host.beside(row,t,136,136);
            if(id.equals(active))selected=t;
        }
        host.add(stack,host.button("＋   Profil hinzufügen",()->edit(null),true),260,48,10);
        host.add(stack,host.button("Aktives Profil umbenennen",()->edit(active),false),260,48,0);
        dialog.setContentView(scroll);dialog.show();
        if(selected!=null)selected.requestFocus();
        stack.setAlpha(0f);stack.setTranslationY(hostSize(12));
        stack.animate().alpha(1).translationY(0).setDuration(280).start();
    }
    private int hostSize(int dp){return Ui.dp(host,dp);}
}
