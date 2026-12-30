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
    EditText input;
    final OrbitAssistant orbit;
    private boolean pending;
    private int token;
    Assistant(MainActivity a){this.a=a;orbit=new OrbitAssistant(a,this);}
    boolean conversation(){return !history.isEmpty();}
    boolean canUndo(){return !before.isEmpty();}
    void invalidate(){
        orbit.clear();
        token++; pending=false; request=null; history.clear();last.clear();before.clear();after.clear();
    }
    void refresh() {
        Map<String,Item> active=new HashMap<>();
        for(Item i:a.items)active.put(i.key,i);
        if(request!=null) {
            int count=request.result.size();
            request.result.replaceAll(i->active.get(i.key));
            request.result.removeIf(i->i==null || i.hidden);
            if(request.result.size()!=count && request.action==op_show)
                history.set(history.size()-1,a.s(request.pick?selected_n:found,request.result.size()));
        }
        if(!active.keySet().containsAll(last))invalidate();
    }
    void show(){
        if(a.orbit) {
            orbit.show(history,request);
            return;
        }
        scroll=new ScrollView(a);
        scroll.setId(android.R.id.list);
        scroll.setVerticalScrollBarEnabled(false);
        a.add(a.body,scroll,BOTH,0,1);
        stream=a.box(false); a.pad(stream,16,8); scroll.addView(stream);
        if(history.isEmpty()) {
            List<Item> samples=a.items.stream().filter(i->!i.hidden && !i.screenshot)
                .limit(5).collect(java.util.stream.Collectors.toList());
            if(!samples.isEmpty()) {
                LinearLayout film=a.box(true);
                for(Item item:samples) {
                    if(film.getChildCount()>0)a.gap(film,2);
                    ImageView tile=new ImageView(a);
                    tile.setScaleType(ImageView.ScaleType.CENTER_CROP);
                    a.thumb(tile,item,384);
                    tile.setContentDescription(item.name);
                    a.click(tile,()->a.detail(item,tile));
                    a.add(film,tile,0,91,1);
                }
                stream.addView(film);
            }
            a.gap(stream,20);
            TextView intro=a.text(a.s(ask),23,a.ink,true);
            a.pad(intro,3,6);
            stream.addView(intro);
            a.gap(stream,12);
            int[] examples={example1,example2,example3,example4};
            int[] icons={R.drawable.ic_search,R.drawable.ic_video,R.drawable.ic_spark,R.drawable.ic_time};
            for(int j=0;j<examples.length;j++) {
                int res=examples[j];
                LinearLayout example=a.box(true);
                a.pad(example,5,12);
                a.add(example,a.icon(icons[j],j==2?a.ice:a.muted,21),21,21,0);
                a.gap(example,12);
                a.add(example,a.text(a.s(res),15,a.ink,false),0,WRAP,1);
                a.add(example,a.icon(R.drawable.ic_arrow,a.muted,18),18,18,0);
                a.click(example,()->send(a.s(res),false));
                stream.addView(example);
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
        LinearLayout bar=a.box(true);a.pad(bar,14,10);
        input=new EditText(a);
        input.setId(android.R.id.edit);
        input.setSingleLine();input.setHint(ask_hint);input.setHintTextColor(a.muted);
        input.setTextColor(a.ink);input.setTextSize(15);a.shape(input,a.wash,24);a.pad(input,16,8);
        input.setImeOptions(EditorInfo.IME_ACTION_SEND);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(240)});
        input.setOnEditorActionListener((v,id,e)->{
            if(id==EditorInfo.IME_ACTION_SEND || e!=null && e.getAction()==KeyEvent.ACTION_DOWN && e.getKeyCode()==KeyEvent.KEYCODE_ENTER){
                send(v.getText().toString(),false);return true;
            }return false;
        });
        a.add(bar,input,0,48,1);a.gap(bar,8);
        ImageView send=a.button(R.drawable.ic_send,submit,a.onAccent,()->send(input.getText().toString(),false));
        a.shape(send,a.accent,24);
        a.add(bar,send,48,48,0);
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
            a.thumb(v,i,384);
            v.setContentDescription(i.name);
            a.click(v,()->a.detail(i,v));
            if(k>0)a.gap(row,2);
            a.add(row,v,0,110,1);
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
    void external(){
        String value=input.getText().toString().trim();
        if(value.isEmpty()){a.toast(a.s(input_needed));return;}
        if(pending)return;
        Vision client=a.vision;
        if(client==null){a.toast(a.s(chat_not_ready));a.configure();return;}
        new AlertDialog.Builder(a).setMessage(a.s(text_notice,client.endpoint)).setNegativeButton(cancel,null)
            .setPositiveButton(send,(d,w)->{
                pending=true;int id=++token;
                if(a.orbit)orbit.thinking();
                else a.toast(a.s(thinking));
                a.requests.execute(()->{
                    String valueOut;
                    try {valueOut=client.interpret(value);} catch(Exception e){valueOut="";}
                    String result=valueOut;
                    a.runOnUiThread(()->{
                        if(token!=id || a.isDestroyed())return;
                        pending=false;
                        if(a.orbit)orbit.idle();
                        if(result.isEmpty() || result.length()>240){a.toast(a.s(model_bad));return;}
                        if(a.page==4 && a.selection==null && a.active)send(result,true);
                    });
                });
            }).show();
    }
    void send(String text,boolean model){
        if(text.trim().isEmpty()){a.toast(a.s(input_needed));return;}
        token++;pending=false;
        a.getSystemService(InputMethodManager.class).hideSoftInputFromWindow(input.getWindowToken(),0);
        List<Item> previous=new ArrayList<>();
        Map<String,Item> active=new HashMap<>();
        for(Item i:a.items)active.put(i.key,i);
        for(String id:last)if(active.containsKey(id))previous.add(active.get(id));
        Curator source=a.curator;
        if(a.orbit) {
            int id=token;
            orbit.thinking();
            Item reference=orbit.reference();
            a.images.execute(()->{
                Request result=reference==null?new Request(a,source,text,previous):orbit.similar(source,reference,text);
                a.runOnUiThread(()->{
                    if(id!=token || a.isDestroyed())return;
                    orbit.idle();
                    if(!a.active || a.page!=4 || a.selection!=null || a.items!=source.all)return;
                    orbit.finish();
                    receive(reference==null?text:result.raw,model,active,result);
                });
            });
            return;
        }
        receive(text,model,active,new Request(a,source,text,previous));
    }
    void present(String title,List<Item> group,boolean highlights) {
        token++;pending=false;
        orbit.finish();
        receive(title,false,Collections.emptyMap(),new Request(a,a.curator,title,group,highlights));
    }
    private void receive(String text,boolean model,Map<String,Item> active,Request r) {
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
        if(a.orbit && r.action!=undo)a.layoutPage();
        else a.render();
    }
    private String label(Request r) {return r.action==op_tag?a.s(tag_action,r.tag):a.s(r.action);}
    void createAlbum(List<Item> items,String name) {
        if(request==null || items.isEmpty() || !new HashSet<>(request.result).containsAll(items)){
            a.toast(a.s(review_stale));return;
        }
        Request album=new Request(a,a.curator,name,items,false);
        album.action=op_tag;
        album.tag=name;
        confirm(album,request);
    }
    void confirm(Request r) {confirm(r,r);}
    private void confirm(Request r,Request source) {
        new AlertDialog.Builder(a).setTitle(ask_confirm).setMessage(a.s(commit_confirm,label(r),r.result.size()))
            .setNegativeButton(cancel,null).setPositiveButton(apply,(d,w)->{
                if(request!=source || r.result.isEmpty() || !a.active || !a.items.contains(r.result.get(0)))return;
                field=r.action==op_tag?"note":r.action==star?"favorite":"hidden";
                before.clear();after.clear();
                for(Item i:r.result) {
                    String orig=value(i);
                    String next=r.action==op_tag?(Arrays.asList(orig.split("\\s+")).contains(r.tag)?orig:(orig+" "+r.tag).trim()):"1";
                    if(!orig.equals(next)){before.put(i.key,orig);after.put(i.key,next);}
                }
                write(r.result,after);
                history.set(history.size()-1,r!=source?a.s(album_ok,r.tag):a.s(ack,before.size()));
                request=a.orbit && r.action!=hide?new Request(a,a.curator,source.raw,r.result,false):null;
                if(r.action==hide || r!=source)last.clear();
                if(r!=source)for(Item item:r.result)last.add(item.key);
                if(a.selection!=null && r!=source) {
                    a.curator=new Curator(a,a.prefs,a.items);
                    a.go(4);
                }
                else a.render();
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
