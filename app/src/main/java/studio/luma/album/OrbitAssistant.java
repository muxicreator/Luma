package studio.luma.album;

import android.app.AlertDialog;
import android.graphics.drawable.GradientDrawable;
import android.text.*;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import java.time.YearMonth;
import java.util.*;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import studio.luma.album.Library.Item;
import static studio.luma.album.Screen.*;
import static studio.luma.album.R.string.*;

final class OrbitAssistant {
    private final MainActivity a;
    private final Assistant chat;
    private OrbitView core;
    private LinearLayout ideas;
    private ImageView submit;
    private String draft="",referenceKey="";
    private int start;
    private boolean working;
    private record Idea(String title,List<Item> items,boolean highlights) {}

    OrbitAssistant(MainActivity a,Assistant chat){this.a=a;this.chat=chat;}

    void typing(boolean active) {
        if(ideas!=null)ideas.setVisibility(active?View.GONE:View.VISIBLE);
    }

    void show(List<String> history,Request result) {
        ideas=null;
        ScrollView scroll=new ScrollView(a);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFillViewport(true);
        a.add(a.body,scroll,BOTH,0,1);
        LinearLayout panel=a.box(false);
        scroll.addView(panel);
        core=new OrbitView(a);
        if(history.isEmpty()) {
            a.add(panel,new Space(a),1,0,.4f);
            int screen=a.getResources().getConfiguration().screenHeightDp;
            a.add(panel,core,BOTH,Math.min(196,Math.max(122,screen-626)),0);
            TextView greeting=a.text(a.s(orbit_hello),25,a.ink,false);
            greeting.setGravity(Gravity.CENTER);
            greeting.setLetterSpacing(.012f);
            panel.addView(greeting);
            a.gap(panel,screen<790?12:22);
            a.add(panel,new Space(a),1,0,.45f);
            ideas=a.box(false);
            a.pad(ideas,22,0);
            panel.addView(ideas);
            updateSuggestions();
            a.add(panel,new Space(a),1,0,1);
        } else {
            results(panel,history,result);
            core.state(OrbitView.State.COMPLETE);
        }
        composer();
        if(working)thinking();
    }

    private List<Idea> suggestions() {
        List<Idea> list=new ArrayList<>();
        List<Item> photos=new ArrayList<>(),screenshots=new ArrayList<>(),favorites=new ArrayList<>(),
            portraits=new ArrayList<>(),month=new ArrayList<>(),similarItems=new ArrayList<>();
        YearMonth now=YearMonth.now();
        Map<String,List<Item>> places=new LinkedHashMap<>();
        for(Item i:a.items) {
            if(i.hidden || i.video)continue;
            if(i.screenshot){if(screenshots.size()<50)screenshots.add(i);continue;}
            photos.add(i);
            if(i.favorite)favorites.add(i);
            if(YearMonth.from(Curator.date(i)).equals(now))month.add(i);
            if(i.analysis!=null && i.analysis.faces.size()>1)portraits.add(i);
            if(a.curator.byBurst.containsKey(i.key))similarItems.add(i);
            String place=a.curator.places.get(i.key);
            if(place!=null)places.computeIfAbsent(place,k->new ArrayList<>()).add(i);
        }
        Curator.Group trip=a.curator.events.stream().filter(g->g.theme.equals(a.s(travel_title))).findFirst().orElse(null);
        if(trip!=null)add(list,a.s(trip_prompt),trip.items.stream().filter(i->!i.video).collect(Collectors.toList()),false);
        add(list,a.s(month_prompt),a.curator.highlights(month,12),true);
        add(list,a.s(shots_prompt),screenshots,false);
        add(list,a.s(similar_prompt),similarItems,false);
        add(list,a.s(person_prompt_orbit),portraits,false);
        add(list,a.s(favorites_prompt),favorites,false);
        for(Curator.Group g:a.curator.events) {
            if(g!=trip)add(list,a.s(event_prompt,g.title),g.items,false);
            if(list.size()>=8)break;
        }
        for(Map.Entry<String,List<Item>> place:places.entrySet()) {
            add(list,a.s(scene_prompt,place.getKey()),place.getValue(),false);
            if(list.size()>=10)break;
        }
        if(month.isEmpty())add(list,a.s(recent_prompt),a.curator.highlights(photos.subList(0,Math.min(100,photos.size())),12),true);
        if(list.size()<4)add(list,a.s(example2),a.items.stream().filter(i->!i.hidden && i.video)
            .sorted(Comparator.comparingLong((Item i)->i.bytes).reversed()).collect(Collectors.toList()),false);
        return list;
    }
    private void add(List<Idea> list,String title,List<Item> items,boolean highlights) {
        if(!items.isEmpty() && list.stream().noneMatch(x->x.items.equals(items)))list.add(new Idea(title,items,highlights));
    }
    void updateSuggestions() {
        if(ideas==null)return;
        ideas.removeAllViews();
        List<Idea> list=suggestions();
        if(list.isEmpty()) {
            TextView empty=a.text(a.s(orbit_empty),15,a.muted,false);
            empty.setGravity(Gravity.CENTER);
            a.pad(empty,6,24);
            ideas.addView(empty);
            a.add(ideas,a.action(a.s(access),false,a::permission),BOTH,48,0);
            return;
        }
        LinearLayout heading=a.box(true);
        TextView title=a.text(a.s(for_you),14,a.muted,false);
        title.setLetterSpacing(.06f);
        a.add(heading,title,0,WRAP,1);
        if(list.size()>4) {
            LinearLayout change=a.box(true);
            a.add(change,a.icon(R.drawable.ic_shuffle,a.muted,16),16,16,0);
            a.gap(change,6);
            change.addView(a.text(a.s(shuffle),13,a.muted,false));
            a.add(heading,change,WRAP,42,0);
            a.click(change,()->{
                start=(start+Math.min(4,list.size()-4))%list.size();
                updateSuggestions();a.arrive(ideas);
            });
        }
        a.add(ideas,heading,BOTH,42,0);
        Set<String> used=new HashSet<>();
        for(int j=0;j<Math.min(4,list.size());j++) {
            Idea idea=list.get((start+j)%list.size());
            LinearLayout row=a.box(true);
            FrameLayout stack=new FrameLayout(a);
            List<Item> covers=new ArrayList<>();
            for(Item i:idea.items)if(!used.contains(Curator.identity(i)) && !reserved(i,idea,list)) {
                covers.add(i);if(covers.size()==2)break;
            }
            for(Item i:idea.items) {
                if(covers.size()>=2)break;
                if(!covers.contains(i))covers.add(i);
            }
            for(int k=covers.size()-1;k>=0;k--) {
                Item i=covers.get(k);
                used.add(Curator.identity(i));
                ImageView v=picture(i,10,192);
                v.setRotation(k==0?(covers.size()==1?0:-5):9);
                FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(a.dp(45),a.dp(48),Gravity.CENTER_VERTICAL);
                lp.leftMargin=a.dp(k==0?3:13);
                v.setForeground(rim(10,0x50ffffff));
                if(k==1)v.setAlpha(.75f);
                stack.addView(v,lp);
            }
            a.add(row,stack,64,64,0);
            a.gap(row,12);
            TextView name=a.text(idea.title,16,a.ink,false);
            name.setMaxLines(2);
            name.setEllipsize(TextUtils.TruncateAt.END);
            a.add(row,name,0,WRAP,1);
            a.gap(row,6);
            a.add(row,a.icon(R.drawable.ic_arrow,0xff8fa5bc,19),19,19,0);
            a.click(row,()->chat.present(idea.title,idea.items,idea.highlights));
            a.add(ideas,row,BOTH,a.getResources().getConfiguration().screenHeightDp<790?65:74,0);
        }
    }
    private boolean reserved(Item photo,Idea idea,List<Idea> all) {
        for(Idea other:all)if(other.items.size()<=2 && idea.items.size()>2 && other.items.contains(photo))return true;
        return false;
    }
    private GradientDrawable rim(int radius,int stroke) {
        GradientDrawable d=new GradientDrawable();
        d.setCornerRadius(a.dp(radius));
        d.setStroke(Math.max(1,(int)(a.dp(1)*.72)),stroke);
        return d;
    }
    ImageView picture(Item i,int radius,int edge) {
        ImageView v=new ImageView(a);
        v.setScaleType(ImageView.ScaleType.CENTER_CROP);
        a.shape(v,a.wash,radius);
        v.setContentDescription(i.name);
        a.thumb(v,i,edge);
        return v;
    }
    void pick(int title,Consumer<Item> choose) {
        List<Item> options=a.items.stream().filter(i->!i.video && !i.hidden).collect(Collectors.toList());
        if(options.isEmpty()){a.toast(a.s(empty));return;}
        GridView grid=new GridView(a);
        grid.setNumColumns(3);
        grid.setVerticalSpacing(a.dp(4));grid.setHorizontalSpacing(a.dp(4));
        a.pad(grid,16,12);
        grid.setAdapter(new BaseAdapter(){
            public int getCount(){return options.size();}
            public Item getItem(int p){return options.get(p);}
            public long getItemId(int p){return p;}
            public View getView(int pos,View reuse,ViewGroup parent){
                Item item=getItem(pos);
                ImageView tile=reuse==null?picture(item,8,384):(ImageView)reuse;
                if(reuse!=null)a.thumb(tile,item,384);
                tile.setContentDescription(item.name);
                tile.setLayoutParams(new AbsListView.LayoutParams(BOTH,grid.getColumnWidth()));
                return tile;
            }
        });
        AlertDialog dialog=new AlertDialog.Builder(a).setTitle(title).setView(grid).setNegativeButton(cancel,null).show();
        grid.setOnItemClickListener((p,v,n,id)->{dialog.dismiss();choose.accept(options.get(n));});
    }

    private VoiceInput voice;
    private GradientDrawable shell;
    private void composer() {
        LinearLayout tray=a.box(false);
        a.pad(tray,18,12);
        a.body.addView(tray);
        LinearLayout bar=a.box(true);
        shell=rim(32,0x665f96be);
        shell.setColor(a.surface);
        bar.setBackground(shell);
        a.pad(bar,8,0);
        a.add(tray,bar,BOTH,62,0);
        Item ref=reference();
        if(ref==null) {
            referenceKey="";
            a.add(bar,a.button(R.drawable.ic_photos,add_image,a.accent,()->pick(add_image,i->{
                if(i.analysis==null){a.toast(a.s(ref_wait));return;}
                referenceKey=i.key;
                a.layoutPage();
            })),44,44,0);
        } else {
            ImageView thumb=picture(ref,12,192);
            a.click(thumb,()->{referenceKey="";a.layoutPage();});
            a.add(bar,thumb,40,40,0);
            a.add(bar,a.button(R.drawable.ic_close,dismiss,a.muted,()->{referenceKey="";a.layoutPage();}),30,44,0);
        }
        a.gap(bar,6);
        EditText input=chat.input=new EditText(a);
        input.setId(android.R.id.edit);
        input.setSingleLine();
        input.setBackground(null);
        input.setTextColor(a.ink);
        input.setTextSize(16);
        input.setHintTextColor(a.muted);
        input.setHint(ref!=null?ref_hint:chat.conversation()?follow_hint:orbit_hint);
        input.setImeOptions(EditorInfo.IME_ACTION_SEND);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(240)});
        a.pad(input,0,0);
        input.setText(draft);input.setSelection(input.length());
        a.add(bar,input,0,BOTH,1);
        a.gap(bar,4);
        submit=a.button(R.drawable.ic_wave,voice_input,a.onAccent,this::submit);
        a.shape(submit,a.accent,24);
        a.add(bar,submit,46,46,0);
        input.setOnEditorActionListener((v,id,e)->{
            if(id==EditorInfo.IME_ACTION_SEND || e!=null && e.getKeyCode()==KeyEvent.KEYCODE_ENTER && e.getAction()==KeyEvent.ACTION_DOWN) {
                if(!draft.trim().isEmpty() || ref!=null)submit();
                return true;
            }
            return false;
        });
        input.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void afterTextChanged(Editable e){}
            public void onTextChanged(CharSequence s,int start,int before,int count){
                if(chat.input!=input)return;
                draft=s.toString();
                updateButton();
            }
        });
        input.setOnFocusChangeListener((v,focus)->shell.setStroke(a.dp(1),focus?0xbb8bcfff:0x665f96be));
        updateButton();
        if(voice!=null)listeningState(true);
    }
    Item reference() {
        if(referenceKey.isEmpty())return null;
        for(Item i:a.items)if(i.key.equals(referenceKey) && !i.hidden && i.analysis!=null)return i;
        return null;
    }
    Request similar(Curator source,Item ref,String text) {
        List<Item> near=new ArrayList<>();
        for(Item i:source.all)if(i!=ref && !i.video && !i.hidden && i.analysis!=null && ref.analysis.alike(i.analysis))near.add(i);
        near.sort(Comparator.comparingInt(i->Long.bitCount(ref.analysis.signature^i.analysis.signature)));
        boolean plain=text.equals(a.s(ref_search));
        Request result=new Request(a,source,plain?text:a.s(ref_with_text,text),near,false);
        if(!plain && !near.isEmpty()) {
            Request filter=new Request(a,source,a.s(refine_scope)+text,near);
            if(filter.action!=op_show && filter.failure==0)result.failure=ref_only;
            else if(filter.failure!=0)result.failure=filter.failure;
            result.result.clear();
            if(result.failure==0)result.result.addAll(filter.result);
        }
        if(near.isEmpty())result.failure=ref_none;
        return result;
    }
    private void updateButton() {
        int label=voice!=null?voice_cancel:draft.trim().isEmpty() && referenceKey.isEmpty()?voice_input:R.string.submit;
        if(submit.getTag()!=null && (int)submit.getTag()==label)return;
        submit.setTag(label);
        submit.setContentDescription(a.s(label));
        submit.setImageResource(label==voice_input?R.drawable.ic_wave:label==voice_cancel?R.drawable.ic_close:R.drawable.ic_send);
        submit.setImageTintList(android.content.res.ColorStateList.valueOf(a.onAccent));
        submit.setScaleX(.85f);submit.setScaleY(.85f);
        submit.animate().scaleX(1).scaleY(1).setDuration(180).setInterpolator(EASE).start();
    }
    private void submit() {
        if(working)return;
        if(voice!=null){stopVoice();return;}
        if(draft.trim().isEmpty() && referenceKey.isEmpty())startVoice();
        else chat.send(draft.trim().isEmpty()?a.s(ref_search):draft.trim(),false);
    }
    void startVoice() {
        if(!a.orbit || a.page!=4 || a.selection!=null || voice!=null || !a.ready)return;
        if(!android.speech.SpeechRecognizer.isRecognitionAvailable(a)){a.toast(a.s(voice_missing));return;}
        if(a.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)!=android.content.pm.PackageManager.PERMISSION_GRANTED) {
            a.requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO},VoiceInput.PERMISSION);
            return;
        }
        try {
            voice=new VoiceInput(a,this);
            listeningState(true);
            voice.start();
        } catch(RuntimeException ex) {stopVoice();a.toast(a.s(voice_missing));}
    }
    void voiceResult(String text,boolean done) {
        if(!text.isEmpty()) {
            chat.input.setText(text);
            chat.input.setSelection(chat.input.length());
        }
        if(done) {
            stopVoice();
            if(text.isEmpty())a.toast(a.s(voice_error));
        }
    }
    private void listeningState(boolean listeningNow) {
        core.state(listeningNow?OrbitView.State.LISTENING:OrbitView.State.IDLE);
        chat.input.setHint(listeningNow?listening:chat.conversation()?follow_hint:orbit_hint);
        chat.input.setEnabled(!listeningNow);
        chat.input.setTranslationX(a.dp(5));chat.input.setAlpha(.35f);
        chat.input.animate().alpha(1).translationX(0).setDuration(220).start();
        shell.setStroke(a.dp(1),listeningNow?a.accent:0x665f96be);
        updateButton();
    }
    void stopVoice() {
        if(voice==null)return;
        voice.close();voice=null;
        listeningState(false);
    }
    void thinking() {
        working=true;
        core.state(OrbitView.State.THINKING);
    }
    void idle() {
        working=false;
        core.state(OrbitView.State.IDLE);
    }
    void finish() {
        clear();
        core.state(OrbitView.State.COMPLETE);
    }
    void clear() {
        stopVoice();
        working=false;
        draft=referenceKey="";
    }

    private void results(LinearLayout panel,List<String> history,Request r) {
        LinearLayout intro=a.box(false);
        a.pad(intro,22,14);
        panel.addView(intro);
        TextView question=a.text(history.get(history.size()-2),22,a.ink,false);
        intro.addView(question);
        a.gap(intro,13);
        LinearLayout summary=a.box(true);
        a.add(summary,core,42,42,0);
        a.gap(summary,6);
        boolean matches=r!=null && !r.result.isEmpty();
        String answer=history.get(history.size()-1);
        if(r!=null && !matches)answer=a.s(no_match);
        a.add(summary,a.text(answer,15,a.accent,false),0,WRAP,1);
        if(matches) {
            TextView more=a.text(a.s(orbit_more),14,a.muted,false);
            a.click(more,()->{
                Map<String,Integer> order=new HashMap<>();
                for(Item i:r.result)order.put(i.key,order.size());
                a.chatOrder=order;
                a.select(a.s(query_title),i->!i.hidden && order.containsKey(i.key));
            });
            a.add(summary,more,WRAP,44,0);
        }
        intro.addView(summary);
        if(matches) {
            film(panel,r.result);
            LinearLayout actions=a.box(false);a.pad(actions,18,16);panel.addView(actions);
            if(r.action!=op_show) {
                boolean playback=r.action==play_story;
                a.add(actions,a.action(a.s(playback?play_story:apply),true,()->{
                    if(playback)a.play(a.s(show_recent),r.result);else chat.confirm(r);
                }),BOTH,48,0);
                a.gap(actions,12);
            }
            LinearLayout row=a.box(true);
            action(row,R.drawable.ic_new_album,create_album,()->album(r));
            action(row,R.drawable.ic_sliders,filter_more,this::filter);
            action(row,R.drawable.ic_share,share_set,()->share(r.result));
            actions.addView(row);
        }
        LinearLayout links=a.box(true);a.pad(links,22,4);
        if(chat.canUndo())links.addView(a.action(a.s(undo),false,()->chat.send(a.s(undo),false)));
        a.add(links,new Space(a),0,1,1);
        TextView reset=a.text(a.s(new_chat),14,a.muted,false);
        a.click(reset,()->{chat.invalidate();a.go(4);});
        a.add(links,reset,WRAP,46,0);
        panel.addView(links);
    }
    private void film(LinearLayout panel,List<Item> items) {
        HorizontalScrollView viewport=new HorizontalScrollView(a);
        viewport.setHorizontalScrollBarEnabled(false);
        LinearLayout strip=a.box(true);
        a.pad(strip,18,0);
        viewport.addView(strip);
        int width=Math.min(510,a.getResources().getConfiguration().screenWidthDp);
        int height=Math.min(360,(int)(width*.83f));
        for(int n=0;n<Math.min(15,items.size());) {
            if(n>0)a.gap(strip,6);
            boolean pair=n%3==1 && n+1<items.size();
            LinearLayout col=a.box(false);
            a.add(strip,col,items.size()==1?width-36:pair?(int)(width*.46f):(int)(width*.69f),height,0);
            for(int j=0;j<(pair?2:1);j++) {
                if(j>0)a.gap(col,6);
                Item item=items.get(n++);
                ImageView tile=picture(item,15,pair?512:960);
                a.click(tile,()->a.detail(item,tile));
                a.add(col,tile,BOTH,0,1);
            }
            col.setAlpha(0);col.setTranslationY(a.dp(12));
            col.animate().alpha(1).translationY(0).setStartDelay(45L*n).setDuration(340).setInterpolator(EASE).start();
        }
        panel.addView(viewport);
    }
    private void action(LinearLayout bar,int icon,int label,Runnable run) {
        LinearLayout button=a.box(true);button.setGravity(Gravity.CENTER);
        a.shape(button,a.surface,24);
        a.add(button,a.icon(icon,a.ice,18),18,18,0);
        a.gap(button,5);
        TextView name=a.text(a.s(label),14,a.ink,false);
        name.setGravity(Gravity.CENTER);
        button.addView(name);
        if(bar.getChildCount()>0)a.gap(bar,6);
        a.add(bar,button,0,48,label==share_set?.75f:1);
        a.click(button,run);
    }
    private void album(Request r) {
        LinearLayout form=a.box(false);a.pad(form,20,4);
        EditText name=a.field(form,a.s(album_title),"");
        AlertDialog dialog=new AlertDialog.Builder(a).setTitle(create_album).setView(form)
            .setNegativeButton(cancel,null).setPositiveButton(save,null).show();
        dialog.getButton(-1).setOnClickListener(v->{
            String tag=name.getText().toString().trim().replaceAll("\\s+","_");
            if(tag.isEmpty() || tag.length()>40){name.setError(a.s(album_invalid));return;}
            dialog.dismiss();
            chat.createAlbum(r,tag);
        });
    }
    private void filter() {
        String[] labels={a.s(filter_fav),a.s(filter_people),a.s(filter_best),a.s(filter_text)};
        new AlertDialog.Builder(a).setTitle(choose_filter).setItems(labels,(d,n)->{
            if(n<3)chat.send(n==2?a.s(filter_best_scope):labels[n],false);
            else {
                chat.input.setText(a.s(refine_scope));
                chat.input.setSelection(chat.input.length());
                chat.input.requestFocus();
                chat.input.post(()->a.getSystemService(InputMethodManager.class)
                    .showSoftInput(chat.input,InputMethodManager.SHOW_IMPLICIT));
            }
        }).show();
    }
    private void share(List<Item> items) {
        ArrayList<android.net.Uri> streams=new ArrayList<>();
        boolean photos=false,videos=false;
        for(Item i:items) {
            if(i.video)videos=true;else photos=true;
            streams.add(i.uri);
        }
        android.content.Intent intent=new android.content.Intent(android.content.Intent.ACTION_SEND_MULTIPLE)
            .setType(photos && videos?"*/*":videos?"video/*":"image/*")
            .putParcelableArrayListExtra(android.content.Intent.EXTRA_STREAM,streams)
            .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {a.startActivity(android.content.Intent.createChooser(intent,a.s(share_set)));}
        catch(RuntimeException error){a.toast(a.s(share_fail));}
    }
}
