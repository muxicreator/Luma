package studio.luma.album;

import android.app.AlertDialog;
import android.database.sqlite.SQLiteDatabase;
import android.graphics.Color;
import android.text.*;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import java.util.*;
import studio.luma.album.Library.Item;
import static studio.luma.album.Screen.*;
import static studio.luma.album.R.string.*;

final class Assistant {
    private final MainActivity a;
    private final List<String> history=new ArrayList<>();
    private final List<String> last=new ArrayList<>();
    private final Map<String,String> before=new LinkedHashMap<>(),after=new HashMap<>();
    private String field;
    private Request request;
    private LinearLayout stream;
    private ScrollView scroll;
    private EditText input;
    private boolean pending;
    private int token;
    Assistant(MainActivity a){this.a=a;}
    void invalidate(){
        token++; pending=false; request=null; history.clear();last.clear();before.clear();after.clear();
    }
    void refresh() {
        Map<String,Item> active=new HashMap<>();
        for(Item i:a.items)active.put(i.key,i);
        if(request!=null) {
            request.result.replaceAll(i->active.get(i.key));
            request.result.removeIf(i->i==null || i.hidden);
        }
        if(!active.keySet().containsAll(last))invalidate();
    }
    void show(){
        scroll=new ScrollView(a);
        scroll.setVerticalScrollBarEnabled(false);
        a.add(a.body,scroll,BOTH,0,1);
        stream=a.box(false); a.pad(stream,16,8); scroll.addView(stream);
        if(history.isEmpty()) {
            TextView intro=a.text(a.s(ask),24,a.ink,true); a.pad(intro,4,8); stream.addView(intro);
            TextView hint=a.text(a.s(local_chat),14,a.muted,false); a.pad(hint,4,6);stream.addView(hint);
            a.gap(stream,16);
            for(int res:new int[]{example1,example2,example3,example4}) {
                TextView example=a.action(a.s(res),false,()->send(a.s(res),false));
                a.shape(example,a.surface,16); example.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
                stream.addView(example); a.gap(stream,10);
            }
        } else {
            for(int j=0;j<history.size();j++) {
                boolean mine=j%2==0;
                TextView bubble=a.text(history.get(j),16,mine?a.onAccent:a.ink,false);
                a.shape(bubble,mine?a.accent:a.surface,16);a.pad(bubble,14,11);
                LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(WRAP,WRAP);
                lp.gravity=mine?Gravity.END:Gravity.START;
                bubble.setMaxWidth((int)(a.getResources().getDisplayMetrics().widthPixels*.82));
                stream.addView(bubble,lp); a.gap(stream,10);
            }
            if(request!=null && !request.result.isEmpty()) results();
            scroll.post(()->scroll.fullScroll(View.FOCUS_DOWN));
        }
        HorizontalScrollView tray=new HorizontalScrollView(a);tray.setHorizontalScrollBarEnabled(false);
        LinearLayout tools=a.box(true);a.pad(tools,14,5); tray.addView(tools);
        if(!before.isEmpty())chip(tools,undo,()->send(a.s(undo),false));
        if(!last.isEmpty()) {
            chip(tools,example5,()->send(a.s(example5),false));
            chip(tools,example6,()->{input.setText(example6);input.requestFocus();input.selectAll();});
        }
        chip(tools,external_chat,()->external());
        if(!history.isEmpty()) chip(tools,new_chat,()->{invalidate();a.render();});
        a.body.addView(tray);
        LinearLayout bar=a.box(true);a.pad(bar,14,4);
        input=new EditText(a);
        input.setSingleLine();input.setHint(ask_hint);input.setHintTextColor(a.muted);
        input.setTextColor(a.ink);input.setTextSize(15);a.shape(input,a.surface,18);a.pad(input,12,8);
        input.setImeOptions(EditorInfo.IME_ACTION_SEND);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(240)});
        input.setOnEditorActionListener((v,id,e)->{
            if(id==EditorInfo.IME_ACTION_SEND || e!=null && e.getAction()==KeyEvent.ACTION_DOWN && e.getKeyCode()==KeyEvent.KEYCODE_ENTER){
                send(v.getText().toString(),false);return true;
            }return false;
        });
        a.add(bar,input,0,48,1);a.gap(bar,8);
        bar.addView(a.action(a.s(submit),true,()->send(input.getText().toString(),false)));
        a.body.addView(bar);
    }
    private void chip(LinearLayout tray,int label,Runnable action){
        TextView v=a.action(a.s(label),false,action);
        v.setTextSize(13); a.pad(v,12,6);v.setMinHeight(a.dp(36));
        tray.addView(v);a.gap(tray,7);
    }
    private void results() {
        Request r=request;
        LinearLayout row=a.box(true);
        for(int k=0;k<Math.min(4,r.result.size());k++){
            Item i=r.result.get(k);
            ImageView v=new ImageView(a);v.setScaleType(ImageView.ScaleType.CENTER_CROP);
            a.shape(v,a.wash,10);a.thumb(v,i,384);
            v.setOnClickListener(x->a.detail(i));
            a.add(row,v,72,72,0);a.gap(row,5);
        }
        stream.addView(row);a.gap(stream,8);
        LinearLayout actions=a.box(true);
        actions.addView(a.action(a.s(see_all),false,()->{
            Map<String,Integer> order=new HashMap<>();
            for(Item i:r.result)order.put(i.key,order.size());
            a.chatOrder=order;
            a.select(a.s(query_title),i->!i.hidden && order.containsKey(i.key));
        }));
        a.gap(actions,8);
        if(r.action==play_story) actions.addView(a.action(a.s(play_story),true,()->a.play(a.s(show_recent),r.result)));
        else if(r.action!=op_show) actions.addView(a.action(a.s(apply),true,()->confirm(r)));
        stream.addView(actions);
    }
    private void external(){
        String value=input.getText().toString().trim();
        if(value.isEmpty()){a.toast(a.s(input_needed));return;}
        if(pending)return;
        Vision client=a.vision;
        if(client==null){a.toast(a.s(chat_not_ready));a.configure();return;}
        new AlertDialog.Builder(a).setMessage(a.s(text_notice,client.endpoint)).setNegativeButton(cancel,null)
            .setPositiveButton(send,(d,w)->{
                pending=true;int id=++token;
                a.toast(a.s(thinking));
                a.requests.execute(()->{
                    String valueOut;
                    try {valueOut=client.interpret(value);} catch(Exception e){valueOut="";}
                    String result=valueOut;
                    a.runOnUiThread(()->{
                        if(token!=id || a.isDestroyed())return;
                        pending=false;
                        if(result.isEmpty() || result.length()>240){a.toast(a.s(model_bad));return;}
                        if(a.page==4 && a.selection==null && a.active)send(result,true);
                    });
                });
            }).show();
    }
    private void send(String text,boolean model){
        if(text.trim().isEmpty()){a.toast(a.s(input_needed));return;}
        token++;pending=false;
        a.getSystemService(InputMethodManager.class).hideSoftInputFromWindow(input.getWindowToken(),0);
        List<Item> previous=new ArrayList<>();
        Map<String,Item> active=new HashMap<>();
        for(Item i:a.items)active.put(i.key,i);
        for(String id:last)if(active.containsKey(id))previous.add(active.get(id));
        Request r=new Request(a,a.curator,text,previous);
        request=null;
        history.add(text);
        if(model && r.action!=op_show && r.action!=play_story)history.add(a.s(model_bad));
        else if(r.failure!=0)history.add(a.s(r.failure));
        else if(r.action==undo)history.add(restore(active));
        else {
            request=r;last.clear();
            for(Item i:r.result)last.add(i.key);
            String msg=a.s(r.pick?selected_n:found,r.result.size());
            if(r.action!=op_show && r.action!=play_story)msg+="\n"+a.s(confirm_header,label(r));
            history.add(msg);
        }
        if(history.size()>24)history.subList(0,2).clear();
        a.render();
    }
    private String label(Request r) {return r.action==op_tag?a.s(tag_action,r.tag):a.s(r.action);}
    private void confirm(Request r) {
        new AlertDialog.Builder(a).setTitle(ask_confirm).setMessage(a.s(commit_confirm,label(r),r.result.size()))
            .setNegativeButton(cancel,null).setPositiveButton(apply,(d,w)->{
                if(request!=r || r.result.isEmpty() || !a.active)return;
                field=r.action==op_tag?"note":r.action==star?"favorite":"hidden";
                before.clear();after.clear();
                for(Item i:r.result) {
                    String orig=value(i);
                    String next=r.action==op_tag?(Arrays.asList(orig.split("\\s+")).contains(r.tag)?orig:(orig+" "+r.tag).trim()):"1";
                    if(!orig.equals(next)){before.put(i.key,orig);after.put(i.key,next);}
                }
                write(r.result,after);
                history.set(history.size()-1,a.s(ack,before.size()));
                request=null;if(r.action==hide)last.clear();a.render();
            }).show();
    }
    private String value(Item i){
        return field.equals("note")?i.note:(field.equals("favorite")?i.favorite:i.hidden)?"1":"0";
    }
    private void write(List<Item> items,Map<String,String> values) {
        SQLiteDatabase db=a.db.getWritableDatabase();
        db.beginTransaction();
        try {
            for(Item i:items)if(values.containsKey(i.key))a.db.save(i,field,values.get(i.key));
            db.setTransactionSuccessful();
        } finally {db.endTransaction();}
        for(Item i:items) if(values.containsKey(i.key)) {
            String v=values.get(i.key);
            if(field.equals("note"))i.note=v;
            else if(field.equals("favorite"))i.favorite=v.equals("1");
            else i.hidden=v.equals("1");
        }
    }
    private String restore(Map<String,Item> current) {
        if(before.isEmpty())return a.s(void_undo);
        List<Item> selected=new ArrayList<>();
        for(String id:before.keySet()){
            Item i=current.get(id);
            if(i==null || !value(i).equals(after.get(id)))return a.s(undo_conflict);
            selected.add(i);
        }
        write(selected,before);before.clear();after.clear();
        return a.s(reverted);
    }
}
