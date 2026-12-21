package at.nightwave.iptv;

import android.app.*;
import android.content.*;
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
        return p.getString("name."+p.getString("active","main"),Labels.get(R.string.nw_main_profile));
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
        EditText name=host.field(Labels.get(R.string.nw_profile_name),id==null?"":prefs.getString("name."+id,Labels.get(R.string.nw_main_profile)),android.text.InputType.TYPE_CLASS_TEXT);
        name.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(20)});
        AlertDialog form=new AlertDialog.Builder(host).setTitle(id==null?Labels.get(R.string.nw_create_profile):Labels.get(R.string.nw_rename_profile))
            .setView(name).setNegativeButton(Labels.get(R.string.nw_cancel),null).setPositiveButton(Labels.get(R.string.nw_save),null).show();
        form.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            String value=name.getText().toString().trim();
            if(value.isEmpty()){name.setError(Labels.get(R.string.nw_enter_a_name));return;}
            for(String other:ids())if(!other.equals(id) && prefs.getString("name."+other,Labels.get(R.string.nw_main_profile)).equalsIgnoreCase(value)){
                name.setError(Labels.get(R.string.nw_name_already_taken));return;
            }
            String target=id==null?UUID.randomUUID().toString():id;
            prefs.edit().putString("name."+target,value).apply();
            form.dismiss();select(target);
        });
    }
    void dismiss(){dialog.dismiss();}
    void show(){
        FrameLayout screen=new FrameLayout(host);
        screen.setBackgroundColor(Ui.BG);
        NightScene art=new NightScene(host,38,false);
        screen.addView(art,new FrameLayout.LayoutParams(-1,-1));
        boolean wide=host.getResources().getConfiguration().screenWidthDp>=600;
        int inset=hostSize(wide?48:18);
        LinearLayout page=host.vertical();host.open(page);
        page.setPadding(inset,hostSize(wide?26:14),inset,hostSize(wide?22:12));
        screen.addView(page,new FrameLayout.LayoutParams(-1,-1));
        TextView brand=host.text("NIGHTWAVE",wide?24:19,Ui.ACCENT,true);
        brand.setLetterSpacing(.17f);
        host.add(page,brand,-2,-2,6);
        ScrollView scroll=new ScrollView(host);scroll.setFillViewport(true);scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        page.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout stack=host.vertical();stack.setGravity(Gravity.CENTER_VERTICAL);host.open(stack);
        stack.setPadding(hostSize(10),hostSize(12),hostSize(10),hostSize(12));
        scroll.addView(stack);
        host.add(stack,host.text(Labels.get(R.string.nw_choose_profile),wide?23:19,Ui.TEXT,true),-2,-2,14);
        String active=prefs.getString("active","main");
        View selected=null;
        List<String> all=ids();Collections.sort(all);
        all.remove("main");all.add(0,"main");
        View last=null;
        int size=wide?70:60;
        for(String id:all){
            String label=prefs.getString("name."+id,Labels.get(R.string.nw_main_profile));
            LinearLayout row=host.horizontal();row.setFocusable(true);
            row.setClipChildren(false);row.setClipToPadding(false);
            row.setContentDescription(label);row.setTag("profile:"+id);row.setId(View.generateViewId());
            row.setOnClickListener(v->select(id));
            row.setOnHoverListener((v,e)->{if(e.getAction()==MotionEvent.ACTION_HOVER_ENTER)v.requestFocusFromTouch();return false;});
            row.setOnLongClickListener(v->{edit(id);return true;});
            FrameLayout tile=new FrameLayout(host);
            tile.setBackground(Ui.round(host,0xff151515,12));tile.setClipToOutline(true);
            tile.addView(new NightScene(host,id.hashCode(),true),new FrameLayout.LayoutParams(-1,-1));
            String initial=label.substring(0,label.offsetByCodePoints(0,1)).toUpperCase(Locale.GERMAN);
            TextView letter=host.text(initial,22,Ui.TEXT,true);
            letter.setGravity(Gravity.BOTTOM|Gravity.START);
            letter.setPadding(hostSize(7),0,0,hostSize(2));
            tile.addView(letter,new FrameLayout.LayoutParams(-1,-1));
            host.beside(row,tile,size,size);
            TextView name=host.text(label,wide?20:17,Ui.MUTED,true);
            name.setSingleLine();name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            name.setShadowLayer(5,0,1,0xff000000);
            row.addView(name,new LinearLayout.LayoutParams(0,-2,1));
            tile.setForeground(Ui.stroke(host,0,12,1,0xff555555));
            row.setOnFocusChangeListener((v,focus)->{
                tile.setForeground(Ui.stroke(host,0,12,focus?3:1,focus?Ui.ACCENT:0xff555555));
                name.setTextColor(focus?Ui.TEXT:Ui.MUTED);
                name.animate().translationX(focus?hostSize(9):0).setDuration(180).start();
                Ui.animateFocus(tile,focus,1.10f,hostSize(4));
            });
            host.add(stack,row,wide?340:-1,size+8,6);
            last=row;
            if(active.equals(id))selected=row;
        }
        LinearLayout actions=host.horizontal();host.open(actions);
        actions.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);
        TextView rename=host.button(Labels.get(R.string.nw_edit_profile),()->{
            String[] names=new String[all.size()];
            for(int i=0;i<names.length;i++)names[i]=prefs.getString("name."+all.get(i),Labels.get(R.string.nw_main_profile));
            new AlertDialog.Builder(host).setTitle(Labels.get(R.string.nw_edit_profile)).setItems(names,(d,n)->edit(all.get(n))).show();
        },false);
        TextView create=host.button(Labels.get(R.string.nw_add_profile),()->edit(null),false);
        create.setTag("profile:add");rename.setTag("profile:edit");
        for(TextView action:new TextView[]{rename,create}){
            action.setId(View.generateViewId());action.setTextSize(wide?14:12);
            action.setPadding(hostSize(wide?15:7),0,hostSize(wide?15:7),0);
            action.setBackground(Ui.pill(host,0x6b393f41,22));
            action.setNextFocusUpId(last.getId());
            actions.addView(action);
        }
        ((LinearLayout.LayoutParams)create.getLayoutParams()).leftMargin=hostSize(8);
        last.setNextFocusDownId(rename.getId());
        host.add(page,actions,-1,-2,0);
        dialog.setContentView(screen);dialog.show();
        if(selected!=null)selected.requestFocus();
        stack.setAlpha(0f);stack.setTranslationX(-hostSize(15));
        stack.animate().alpha(1).translationX(0).setDuration(300).start();
        art.setAlpha(0f);art.setScaleX(1.05f);art.setScaleY(1.05f);
        art.animate().alpha(1).scaleX(1).scaleY(1).setDuration(800).start();
    }
    private int hostSize(int dp){return Ui.dp(host,dp);}
}
