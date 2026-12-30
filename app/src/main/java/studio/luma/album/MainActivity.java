package studio.luma.album;

import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.*;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.text.*;
import android.text.format.Formatter;
import android.util.LruCache;
import android.util.SparseArray;
import android.view.*;
import android.widget.*;
import com.google.mlkit.vision.label.ImageLabeler;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Predicate;
import studio.luma.album.Library.Item;
import static android.Manifest.permission.*;
import static studio.luma.album.R.string.*;

public class MainActivity extends Screen {
    private final ExecutorService jobs=Executors.newSingleThreadExecutor();
    final ExecutorService images=Executors.newFixedThreadPool(3);
    final ExecutorService requests=Executors.newSingleThreadExecutor();
    final LruCache<String,Bitmap> cache=new LruCache<>(24*1024*1024) {
        protected int sizeOf(String k,Bitmap b) { return b.getAllocationByteCount(); }
    };
    Library db;
    SharedPreferences prefs;
    private AppUpdates updates;
    LinearLayout root,body;
    Curator curator;
    Playback playback;
    int momentTab;
    private TextView status;
    private View navigation;
    private boolean typing;
    private boolean searching;
    private GridView photoGrid;
    private EditText query;
    private Parcelable galleryState;
    Timeline home;
    int grouping,columns;
    String prompt="";
    private static final int[] NAV_ICONS={R.drawable.ic_photos,R.drawable.ic_albums,
        R.drawable.ic_organize,R.drawable.ic_time,R.drawable.ic_chat};
    private static final int[] NAV_LABELS={gallery,albums,tidy,moments,assistant_tab};
    List<Item> items=new ArrayList<>();
    int page,filter,tab;
    final Assistant assistant=new Assistant(this);
    Map<String,Integer> chatOrder=Collections.emptyMap();
    private volatile int generation;
    volatile boolean paused,stop,active;
    boolean indexing,retryIndex,remote,partial,ready,checking,badHash;
    private String remoteProgress="",keyword="",progress="";
    String selection;
    private Predicate<Item> match;
    private Gallery adapter;
    PhotoViewer preview;
    Vision vision;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        db=new Library(this);
        prefs=getSharedPreferences("options",MODE_PRIVATE);
        updates=new AppUpdates(this);
        orbit=prefs.getBoolean("orbit",false);
        if(orbit) {
            setTheme(R.style.Orbit);
            page=4;
        }
        root=box(false);
        columns=prefs.getInt("columns",3);
        applyPalette();
        setContentView(root);
        if (Build.VERSION.SDK_INT>=30) {
            getWindow().setDecorFitsSystemWindows(false);
            root.setOnApplyWindowInsetsListener((v,in)->{
                Insets safe=in.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()|WindowInsets.Type.ime());
                v.setPadding(safe.left,safe.top,safe.right,safe.bottom);
                if(orbit) {
                    typing=in.isVisible(WindowInsets.Type.ime());
                    adjustAssistant();
                }
                return in;
            });
        }
        if (Build.VERSION.SDK_INT>=33) getOnBackInvokedDispatcher().registerOnBackInvokedCallback(0,this::back);
    }
    @Override public void onConfigurationChanged(Configuration config) {
        super.onConfigurationChanged(config);
        if(orbit || dark==isDark(config))return;
        applyPalette();
        if(root.getChildAt(0) instanceof TextView wait) {
            wait.setTextColor(accent);
        } else if(!ready) {
            welcome();
        } else {
            SparseArray<Parcelable> state=new SparseArray<>();
            root.saveHierarchyState(state);
            boolean editing=root.findFocus() instanceof EditText;
            layoutPage();
            root.restoreHierarchyState(state);
            EditText input=root.findViewById(android.R.id.edit);
            if(editing && input!=null)input.requestFocus();
            if(preview!=null)preview.refreshPalette();
        }
    }
    @Override protected void onResume() {
        super.onResume();
        active=true;
        load();
        updates.resume();
    }
    @Override protected void onStop() {
        assistant.orbit.stopVoice();
        if(playback!=null) playback.dialog.dismiss();
        active=false;
        stop=true;
        generation++;
        super.onStop();
    }
    @Override protected void onDestroy() {
        generation++;
        updates.close();
        jobs.shutdownNow(); images.shutdownNow(); requests.shutdownNow();
        super.onDestroy();
    }
    @Override public void onBackPressed() { back(); }
    private void back() {
        if(home!=null && home.clearSearch())return;
        if(home!=null && (grouping!=0 || filter!=0)) {
            grouping=filter=0;
            home.refresh(true);
            return;
        }
        if(searching) { endSearch(); return; }
        if(orbit && page==4 && selection==null && assistant.conversation()) {
            assistant.invalidate();navigate();return;
        }
        if (selection!=null) { selection=null; match=null; keyword=""; navigate(); }
        else if (page!=(orbit?4:0) || filter!=0 || !keyword.isEmpty()) go(orbit?4:0);
        else moveTaskToBack(true);
    }
    void go(int p) {
        assistant.orbit.stopVoice();
        page=p; selection=null; match=null; filter=0; keyword=""; searching=false; navigate();
    }
    private boolean allowed(String p) { return checkSelfPermission(p)==PackageManager.PERMISSION_GRANTED; }
    void permission() {
        int api=Build.VERSION.SDK_INT;
        String[] options=api>=34?new String[]{READ_MEDIA_IMAGES,READ_MEDIA_VIDEO,READ_MEDIA_VISUAL_USER_SELECTED}
            :api>=33?new String[]{READ_MEDIA_IMAGES,READ_MEDIA_VIDEO}:new String[]{READ_EXTERNAL_STORAGE};
        requestPermissions(options,1);
    }
    private void settings() {
        startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+getPackageName())));
    }
    private void welcome() {
        root.removeAllViews();
        ScrollView viewport=new ScrollView(this);
        viewport.setFillViewport(true);
        viewport.setVerticalScrollBarEnabled(false);
        add(root,viewport,BOTH,BOTH,0);
        LinearLayout panel=box(false);
        viewport.addView(panel);
        panel.setGravity(Gravity.CENTER_HORIZONTAL);
        LinearLayout brand=box(true);
        brand.setPadding(dp(26),dp(12),dp(12),0);
        add(brand,text(s(app_name),18,ink,true),0,WRAP,1);
        add(brand,button(R.drawable.ic_orbit,appearance,accent,this::chooseTheme),44,44,0);
        panel.addView(brand);
        add(panel,new Space(this),1,0,1);
        add(panel,orbit?new OrbitView(this):art(),BOTH,154,0);
        add(panel,new Space(this),1,0,.45f);
        add(panel,text(s(welcome),27,ink,true),WRAP,WRAP,0);
        TextView copy=text(s(intro),15,muted,false);
        copy.setLineSpacing(dp(5),1);
        copy.setGravity(Gravity.CENTER);
        pad(copy,34,16);
        panel.addView(copy);
        add(panel,new Space(this),1,0,1);
        LinearLayout actions=box(false);
        pad(actions,26,12);
        actions.setGravity(Gravity.CENTER_HORIZONTAL);
        add(panel,actions,BOTH,WRAP,0);
        add(actions,action(s(authorize),true,this::permission),BOTH,54,0);
        gap(actions,14);
        add(actions,text(s(access_tip),13,muted,false),WRAP,WRAP,0);
        if (prefs.getBoolean("asked",false)) {
            TextView link=text(s(settings),14,accent,true);
            pad(link,10,12);
            link.setOnClickListener(x->settings());
            add(actions,link,WRAP,WRAP,0);
        }
        add(actions,action(s(check_updates),false,updates::check),WRAP,46,0);
        gap(panel,12);
    }
    @Override public void onRequestPermissionsResult(int id,String[] permissions,int[] results) {
        super.onRequestPermissionsResult(id,permissions,results);
        if(id==VoiceInput.PERMISSION) {
            if(allowed(RECORD_AUDIO))assistant.orbit.startVoice();
            else toast(s(voice_denied));
            return;
        }
        prefs.edit().putBoolean("asked",true).apply();
    }
    private void load() {
        int ticket=++generation;
        boolean old=Build.VERSION.SDK_INT<33;
        boolean photos=allowed(old?READ_EXTERNAL_STORAGE:READ_MEDIA_IMAGES);
        boolean movies=allowed(old?READ_EXTERNAL_STORAGE:READ_MEDIA_VIDEO);
        boolean selected=Build.VERSION.SDK_INT>=34 && allowed(READ_MEDIA_VISUAL_USER_SELECTED);
        partial=!(photos&&movies);
        if (preview!=null) { preview.dismiss(); preview=null; }
        if (!photos && !movies && !selected) {
            items.clear(); assistant.invalidate(); cache.evictAll(); ready=false; welcome(); return;
        }
        if (!ready || partial) {
            root.removeAllViews();
            TextView wait=text(s(loading),16,accent,false);
            wait.setGravity(Gravity.CENTER);
            add(root,wait,BOTH,BOTH,0);
        }
        jobs.execute(()->{
            try {
                List<Item> list=db.read(photos||selected,movies||selected);
                if (!active || ticket!=generation) return;
                runOnUiThread(()->{
                    if (ticket!=generation) return;
                    items=list; ready=true; checking=true; badHash=false;
                    progress=s(scan); indexing=true; retryIndex=false; render();
                });
                index(list,ticket);
            } catch (Exception e) {
                runOnUiThread(()->{
                    if (ticket==generation) { ready=false; welcome(); toast(s(error)); }
                });
            }
        });
    }
    private void index(List<Item> list,int ticket) {
        Map<Long,Integer> sizes=new HashMap<>();
        for(Item i:list) sizes.merge(i.bytes,1,Integer::sum);
        boolean missed=false;
        for(Item i:list) {
            if(ticket!=generation) return;
            if (i.hash==null && sizes.get(i.bytes)>1) {
                try { db.fingerprint(i); } catch (Exception e) { missed=true; }
            }
        }
        boolean errors=missed;
        runOnUiThread(()->{
            if (ticket!=generation) return;
            checking=false; badHash=errors;
            if (page==2 && selection==null && !remote) render();
        });
        int ok=0;
        Map<String,String> labelsByHash=new HashMap<>();
        for(Item i:list) if (i.labels!=null) {
            ok++;
            if (i.hash!=null) labelsByHash.put(i.hash,i.labels);
        }
        if(ok<list.size() && !paused) {
            try (ImageLabeler model=Library.model()) {
                int n=0;
                for(Item i:list) {
                    if (ticket!=generation || paused) break;
                    if (i.labels!=null) continue;
                    try {
                        String existing=labelsByHash.get(i.hash);
                        if (existing!=null) {
                            db.save(i,"labels",existing);
                            i.labels=existing;
                        } else {
                            db.classify(i,model);
                            if(i.hash!=null) labelsByHash.put(i.hash,i.labels);
                        }
                        ok++;
                    } catch(Exception ignored) {}
                    if (n++%8==0) update(ticket,s(busy,ok,list.size())+"  ·  "+s(pause),false);
                }
            } catch(Exception ignored) {}
        }
        if(!paused && ticket==generation && list.stream().anyMatch(i->i.analysis==null)) {
            Map<String,String> cache=new HashMap<>();
            int processed=0;
            for(Item i:list) if(i.analysis!=null) {
                processed++;
                if(i.hash!=null) cache.put(i.hash,i.analysis.encode());
            }
            try(Analysis.Engine engine=new Analysis.Engine(db,list)) {
                for(Item i:list) {
                    if(ticket!=generation || paused) break;
                    if(i.analysis!=null) continue;
                    if(processed%10==0 || processed==list.size()-1) update(ticket,s(analyzing,processed,list.size()),false);
                    try {
                        String existing=cache.get(i.hash);
                        Analysis result=existing==null?engine.inspect(i):Analysis.decode(existing);
                        String data=result.encode();
                        db.save(i,"analysis",data);
                        i.analysis=result;
                        if(i.hash!=null) cache.put(i.hash,data);
                        processed++;
                    } catch(Exception e) { android.util.Log.w("Luma","Analysis skipped",e); }
                }
            } catch(Exception | LinkageError e) { android.util.Log.w("Luma","Model unavailable",e); }
        }
        long missing=list.stream().filter(i->i.labels==null || i.analysis==null).count();
        update(ticket,paused?s(resume):missing==0?s(done,ok,list.size()):s(failed,missing),true);
    }
    private void update(int ticket,String message,boolean finish) {
        runOnUiThread(()->{
            if (ticket!=generation || (paused && !finish)) return;
            progress=message; indexing=!finish; retryIndex=finish && items.stream().anyMatch(i->i.labels==null || i.analysis==null);
            if(!remote) showProgress(message);
            if(finish && !remote) {
                if((page==1 || page==3) && selection==null) render();
                else {
                    curator=new Curator(this,prefs,items);
                    if(adapter!=null)adapter.refresh();
                    if(home!=null)home.refresh(false);
                    if(orbit && selection==null && page==4)assistant.orbit.updateSuggestions();
                    if(orbit && selection==null && page==2)layoutPage();
                }
            }
        });
    }
    void play(String title,List<Item> items) {
        if(items.isEmpty())return;
        if(playback!=null)playback.dialog.dismiss();
        playback=new Playback(this,title,items);
        playback.show(0);
    }
    private void showProgress(String message) {
        status.setText(message);
        status.setVisibility(remote || indexing || paused || retryIndex ? View.VISIBLE : View.GONE);
    }
    private void navigate() {
        getSystemService(android.view.inputmethod.InputMethodManager.class).hideSoftInputFromWindow(root.getWindowToken(),0);
        layoutPage();
        arrive(body);
    }
    void render() {
        if(!ready) return;
        curator=new Curator(this,prefs,items);
        layoutPage();
    }
    void layoutPage() {
        if(!ready) return;
        if(home!=null) galleryState=home.save();
        home=null;
        root.removeAllViews(); adapter=null; photoGrid=null; query=null;
        LinearLayout top=box(true);
        top.setPadding(dp(selection!=null?6:20),dp(10),dp(10),dp(8));
        root.addView(top);
        if(selection!=null) add(top,button(R.drawable.ic_back,back,ink,this::back),44,48,0);
        LinearLayout heading=box(false);
        add(top,heading,0,WRAP,1);
        TextView h=text(selection!=null?selection:s(new int[]{orbit?gallery:app_name,albums,orbit?orbit_tidy:tidy,moments,assistant_name}[page]),selection==null?orbit?25:30:21,ink,true);
        h.setSingleLine(); h.setEllipsize(TextUtils.TruncateAt.END);
        h.setLetterSpacing(-.03f);
        heading.addView(h);
        if(page==0 && selection==null) {
            if(partial) heading.addView(text(s(R.string.partial),12,muted,false));
            if(!orbit)add(top,button(R.drawable.ic_albums,albums,ink,()->go(1)),44,44,0);
        }
        if (s(hidden).equals(selection) && items.stream().anyMatch(i->i.hidden)) {
            top.addView(action(s(unfold),false,()->new AlertDialog.Builder(this)
                .setMessage(unfoldcheck).setNegativeButton(cancel,null)
                .setPositiveButton(unfold,(d,b)->{
                    List<Item> archived=new ArrayList<>();
                    for(Item i:items) if(i.hidden) archived.add(i);
                    db.setHidden(archived,false);
                    curator=new Curator(this,prefs,items);
                    go(2);
                }).show()));
            gap(top,8);
        }
        if(selection!=null && page==3) {
            top.addView(action("▶ "+s(watch),false,()->{
                List<Item> selected=curator.highlights(adapter.shown,16);
                if(!selected.isEmpty())play(selection,selected);
            }));gap(top,6);
        }
        if(selection!=null) {
            add(top,button(R.drawable.ic_search,find,ink,this::beginSearch),44,44,0);
        }
        ImageView dots=icon(R.drawable.ic_more,ink,44);
        shape(dots,Color.TRANSPARENT,22);
        dots.setContentDescription(s(more));
        click(dots,()->menu(dots));
        add(top,dots,44,44,0);
        if(orbit && page==4 && selection==null) {
            top.removeAllViews();
            top.setPadding(dp(21),dp(8),dp(16),dp(4));
            if(assistant.conversation())add(top,button(R.drawable.ic_back,back,ink,this::back),38,40,0);
            else add(top,icon(R.drawable.ic_orbit,ice,26),26,28,0);
            gap(top,8);
            TextView brand=text(s(app_name),21,ink,false);
            brand.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
            add(top,brand,0,WRAP,1);
            FrameLayout avatar=new FrameLayout(this);
            shape(avatar,tint,22);
            avatar.setContentDescription(s(profile));
            String portrait=prefs.getString("avatar","");
            Item person=items.stream().filter(i->!i.hidden && i.key.equals(portrait)).findFirst().orElse(null);
            if(person==null)avatar.addView(icon(R.drawable.ic_user,accent,22));
            else avatar.addView(assistant.orbit.picture(person,18,192));
            click(avatar,()->menu(avatar));
            add(top,avatar,36,36,0);
        }
        if(searching) searchBar(top);
        body=box(false);
        add(root,body,BOTH,0,1);
        status=text(remote?remoteProgress:progress,13,accent,false);
        status.setGravity(Gravity.CENTER);
        status.setOnClickListener(v->{
            if(remote){ stop=true; status.setText(s(stopping)); }
            else if(paused || retryIndex) { paused=false; load(); }
            else if(indexing) { paused=true; status.setText(s(resume)); }
        });
        status.setBackgroundColor(tint);
        pad(status,8,9);
        add(root,status,BOTH,WRAP,0);
        showProgress(remote?remoteProgress:progress);
        if(page==0 && selection==null) {
            home=new Timeline(this,galleryState);
            if(!orbit)return;
        }
        View rule=new View(this);
        rule.setBackgroundColor((ink&0xffffff)|0x18000000);
        if(!orbit)root.addView(rule,new LinearLayout.LayoutParams(BOTH,1));
        LinearLayout nav=box(true);
        navigation=nav;
        if(orbit && page==4 && selection!=null)nav.setVisibility(View.GONE);
        nav.setBackgroundColor(canvasColor);
        add(root,nav,BOTH,orbit?62:68,0);
        for(int pos:orbit?new int[]{0,1,4,3,2}:new int[]{0,1,3,4,2}) {
            final int which=pos;
            boolean on=page==pos;
            LinearLayout entry=box(false);
            entry.setGravity(Gravity.CENTER);
            entry.setSelected(on);
            ImageView icon=icon(NAV_ICONS[pos],on?accent:muted,24);
            add(entry,icon,30,26,0);
            gap(entry,3);
            add(entry,text(s(NAV_LABELS[pos]),12,on?accent:muted,on),WRAP,WRAP,0);
            add(nav,entry,0,BOTH,1);
            click(entry,()->{
                if(on && selection==null && filter==0 && !searching) {
                    if(photoGrid!=null)photoGrid.smoothScrollToPosition(0);
                    return;
                }
                go(which);
            });
        }
        if(home!=null)return;
        if(selection!=null) gallery();
        else if(page==1) albums();
        else if(page==3) new Moments(this).show();
        else if(page==4) {assistant.refresh();assistant.show();adjustAssistant();}
        else organize();
    }
    private void adjustAssistant() {
        if(!orbit || page!=4 || selection!=null || navigation==null)return;
        navigation.setVisibility(typing || assistant.conversation()?View.GONE:View.VISIBLE);
        assistant.orbit.typing(typing);
    }
    private void chooseTheme() {
        new AlertDialog.Builder(this).setTitle(appearance)
            .setSingleChoiceItems(new String[]{s(classic_style),s(orbit_style)},orbit?1:0,(dialog,position)->{
                dialog.dismiss();
                if(orbit==(position==1))return;
                prefs.edit().putBoolean("orbit",position==1).apply();
                recreate();
            }).show();
    }
    private void menu(View anchor) {
        PopupMenu pop=new PopupMenu(this,anchor);
        pop.getMenu().add(0,appearance,0,appearance);
        if(orbit && page==4 && selection==null) {
            pop.getMenu().add(0,avatar_change,0,avatar_change);
            pop.getMenu().add(0,external_chat,0,external_chat);
        }
        if(home!=null) {
            pop.getMenu().add(0,density,0,density);
            pop.getMenu().add(0,moments,0,moments);
            pop.getMenu().add(0,assistant_name,0,assistant_name);
            pop.getMenu().add(0,tidy,0,tidy);
        }
        for(int res:new int[]{refresh,access,settings,configure,check_updates})
            pop.getMenu().add(0,res,0,res);
        pop.setOnMenuItemClickListener(m->{
            int id=m.getItemId();
            if(id==appearance)chooseTheme();
            if(id==avatar_change)assistant.orbit.pick(avatar_change,i->{
                prefs.edit().putString("avatar",i.key).apply();
                layoutPage();
            });
            if(id==external_chat)assistant.external();
            if(id==density && home!=null)home.resize(columns==3?4:3,0);
            if(id==moments)go(3);
            if(id==assistant_name)go(4);
            if(id==tidy)go(2);
            if(id==refresh) { paused=false; load(); }
            if(id==access) permission();
            if(id==settings) settings();
            if(id==configure) configure();
            if(id==check_updates) updates.check();
            return true;
        });
        pop.show();
    }

    void select(String name,Predicate<Item> p) {
        selection=name; match=p; keyword=""; searching=false; navigate();
    }
    private void beginSearch() {
        searching=true;
        layoutPage();
        arrive(query);
        query.requestFocus();
        query.post(()->{
            if(query!=null && query.hasFocus()) getSystemService(android.view.inputmethod.InputMethodManager.class)
                .showSoftInput(query,android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
        });
    }
    private void endSearch() {
        searching=false;
        keyword="";
        navigate();
    }
    private void searchBar(LinearLayout top) {
        top.removeAllViews();
        top.setPadding(dp(6),dp(10),dp(16),dp(8));
        add(top,button(R.drawable.ic_back,back,ink,this::endSearch),44,48,0);
        LinearLayout bar=box(true);
        shape(bar,wash,22);
        bar.setPadding(dp(16),0,0,0);
        query=new EditText(this);
        query.setId(android.R.id.edit);
        query.setText(keyword); query.setSingleLine(true); query.setHint(search);
        query.setBackground(null); query.setTextColor(ink); query.setHintTextColor(muted);
        query.setTextSize(15); query.setPadding(0,0,0,0);
        query.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        add(bar,query,0,BOTH,1);
        ImageView clear=button(R.drawable.ic_close,clear_search,muted,()->query.setText(""));
        clear.setVisibility(keyword.isEmpty()?View.INVISIBLE:View.VISIBLE);
        add(bar,clear,44,44,0);
        add(top,bar,0,46,1);
        query.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s,int start,int count,int after) {}
            public void onTextChanged(CharSequence val,int start,int before,int count) {
                keyword=val.toString();
                clear.setVisibility(keyword.isEmpty()?View.INVISIBLE:View.VISIBLE);
                if(adapter!=null) {
                    adapter.refresh();
                    photoGrid.setSelection(0);
                }
            }
            public void afterTextChanged(Editable s) {}
        });
    }
    private void gallery() {
        gap(body,8);
        TextView hint=text(s(items.isEmpty()?empty:none),15,muted,false);
        hint.setGravity(Gravity.CENTER); pad(hint,10,40);
        body.addView(hint);
        photoGrid=new GridView(this);
        photoGrid.setId(android.R.id.list);
        photoGrid.setNumColumns(GridView.AUTO_FIT);
        photoGrid.setColumnWidth(dp(94));
        photoGrid.setVerticalSpacing(dp(2)); photoGrid.setHorizontalSpacing(dp(2));
        photoGrid.setVerticalScrollBarEnabled(false);
        photoGrid.setDrawSelectorOnTop(true);
        add(body,photoGrid,BOTH,0,1);
        adapter=new Gallery(hint);
        photoGrid.setAdapter(adapter);
        if(adapter.multi)adapter.selectionBar();
        photoGrid.setOnItemClickListener((a,v,pos,id)->detail(adapter.getItem(pos),(ImageView)((FrameLayout)v).getChildAt(0)));
    }
    private final class Gallery extends BaseAdapter {
        final List<Item> shown=new ArrayList<>();
        final boolean multi=orbit && page==4;
        final Set<Item> selected=new LinkedHashSet<>();
        TextView toggle,counter;
        View albumButton,shareButton;
        final TextView hint;
        Gallery(TextView h){hint=h;refresh();}
        void selectionBar() {
            LinearLayout bar=box(true);
            pad(bar,16,8);
            toggle=text(s(select_all),15,accent,false);
            click(toggle,()->{
                if(selected.size()==shown.size())selected.clear();
                else selected.addAll(shown);
                updateSelection();
                notifyDataSetChanged();
            });
            add(bar,toggle,70,48,0);
            counter=text("",14,muted,false);
            counter.setGravity(Gravity.CENTER);
            add(bar,counter,0,48,1);
            albumButton=button(R.drawable.ic_new_album,create_album,ice,()->assistant.orbit.album(new ArrayList<>(selected)));
            shareButton=button(R.drawable.ic_share,share_set,ice,()->assistant.orbit.share(new ArrayList<>(selected)));
            add(bar,albumButton,48,48,0);
            add(bar,shareButton,48,48,0);
            body.addView(bar);
            updateSelection();
        }
        void updateSelection() {
            toggle.setText(!selected.isEmpty() && selected.size()==shown.size()?clear_selection:select_all);
            counter.setText(s(pick_count,selected.size()));
            for(View button:new View[]{albumButton,shareButton}) {
                button.setEnabled(!selected.isEmpty());
                button.setAlpha(selected.isEmpty()?.35f:1f);
            }
        }
        void refresh() {
            shown.clear();
            String[] words=keyword.toLowerCase(Locale.ROOT).trim().split("\\s+");
            for(Item i:items) {
                if(!match.test(i))continue;
                if (!keyword.trim().isEmpty()) {
                    String data=i.corpus()+" "+curator.search(i).toLowerCase(Locale.ROOT)+" "+s(i.video?movies:photo)+(i.screenshot?s(screens):"");
                    boolean keep=true;
                    for(String word:words) if(!data.contains(word)) keep=false;
                    if(!keep) continue;
                }
                shown.add(i);
            }
            if(page==4) shown.sort(Comparator.comparingInt(i->chatOrder.getOrDefault(i.key,Integer.MAX_VALUE)));
            else if(s(big).equals(selection)) shown.sort(Comparator.comparingLong((Item i)->i.bytes).reversed());
            hint.setVisibility(shown.isEmpty()?View.VISIBLE:View.GONE);
            if(multi && toggle!=null) {
                selected.retainAll(new HashSet<>(shown));
                updateSelection();
            }
            notifyDataSetChanged();
        }
        public int getCount(){return shown.size();}
        public Item getItem(int i){return shown.get(i);}
        public long getItemId(int i){return i;}
        public View getView(int pos,View reuse,ViewGroup parent) {
            FrameLayout cell=(FrameLayout)reuse;
            if(cell==null) {
                cell=new FrameLayout(MainActivity.this);
                ImageView tile=new ImageView(MainActivity.this);
                tile.setBackgroundColor(wash);
                tile.setScaleType(ImageView.ScaleType.CENTER_CROP);
                cell.addView(tile,new FrameLayout.LayoutParams(BOTH,BOTH));
                TextView badge=text("",11,WHITE,true);
                shape(badge,0xa0212022,5); pad(badge,5,2);
                FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(WRAP,WRAP,Gravity.END|Gravity.BOTTOM);
                lp.setMargins(0,0,dp(5),dp(5)); cell.addView(badge,lp);
                if(multi) {
                    CheckBox mark=new CheckBox(MainActivity.this);
                    mark.setFocusable(false);
                    mark.setButtonDrawable(null);
                    mark.setBackgroundResource(R.drawable.select_photo);
                    FrameLayout.LayoutParams corner=new FrameLayout.LayoutParams(dp(38),dp(38),Gravity.TOP|Gravity.END);
                    cell.addView(mark,corner);
                }
            }
            square(cell,(GridView)parent);
            Item item=getItem(pos);
            ImageView tile=(ImageView)cell.getChildAt(0);
            tile.setContentDescription(item.name);
            thumb(tile,item,384);
            TextView badge=(TextView)cell.getChildAt(1);
            String label=(curator.isPick(item)?s(best)+" ":"")+(item.favorite?"★ ":"")+(item.video?"▶ "+item.time():"");
            if(s(big).equals(selection)) label=size(item.bytes);
            badge.setText(label);
            badge.setVisibility(label.isEmpty()?View.GONE:View.VISIBLE);
            if(multi) {
                CheckBox mark=(CheckBox)cell.getChildAt(2);
                mark.setOnCheckedChangeListener(null);
                mark.setContentDescription(s(choose_photo,item.name));
                mark.setChecked(selected.contains(item));
                mark.setOnCheckedChangeListener((v,on)->{
                    if(on)selected.add(item);else selected.remove(item);
                    updateSelection();
                });
            }
            return cell;
        }
    }
    void square(View tile,GridView parent) {
        // GridView stores attachment flags in its layout params during measurement.
        int edge=parent.getColumnWidth();
        ViewGroup.LayoutParams params=tile.getLayoutParams();
        if(params==null)tile.setLayoutParams(new AbsListView.LayoutParams(BOTH,edge));
        else if(params.height!=edge) {
            params.height=edge;
            tile.setLayoutParams(params);
        }
    }
    private String size(long bytes) {return Formatter.formatShortFileSize(this,bytes);}
    void thumb(ImageView v,Item i,int edge) {
        String id=i.key+"@"+edge;
        if(id.equals(v.getTag()) && v.getDrawable() instanceof android.graphics.drawable.BitmapDrawable) return;
        v.animate().cancel();
        v.setAlpha(1f);
        v.setTag(id);
        Bitmap bitmap=cache.get(id);
        v.setImageBitmap(bitmap);
        if(bitmap!=null) return;
        images.submit(()->{
            if(!id.equals(v.getTag())) return;
            try {
                Bitmap value=db.thumb(i,edge);
                if(edge<=1200) cache.put(id,value);
                runOnUiThread(()->{
                    if(!id.equals(v.getTag()))return;
                    v.setImageBitmap(value);
                    if(!v.isAttachedToWindow())return;
                    v.setAlpha(0f);
                    v.animate().alpha(1).setDuration(155).setInterpolator(EASE).start();
                });
            } catch(Exception ignored) {
                runOnUiThread(()->{
                    if (id.equals(v.getTag())) {
                        v.setImageResource(android.R.drawable.ic_dialog_alert);
                        v.setContentDescription(s(unavailable));
                    }
                });
            }
        });
    }
    private void albums() {
        tabs(body,new int[]{topics,months,dirs},tab,v->{
            tab=v;
            body.removeViews(1,body.getChildCount()-1);
            albumGrid();
            arrive(body.getChildAt(1));
        });
        albumGrid();
    }
    private void albumGrid() {
        Map<String,List<Item>> groups=new LinkedHashMap<>();
        for(Item i:items) if(!i.hidden) {
            Set<String> keys=new LinkedHashSet<>();
            if(tab==0) {
                String words=((i.labels==null?"":i.labels)+" "+i.note).trim();
                if(!words.isEmpty()) keys.addAll(Arrays.asList(words.split("\\s+")));
                if(i.screenshot) keys.add(s(screens));
                if(keys.isEmpty() && i.labels!=null) keys.add(s(unsorted));
            } else keys.add(tab==1?i.month:i.folder);
            for(String key:keys) groups.computeIfAbsent(key,k->new ArrayList<>()).add(i);
        }
        List<String> keys=new ArrayList<>(groups.keySet());
        if(tab!=1) keys.sort(Comparator.comparingInt((String k)->groups.get(k).size()).reversed());
        if(keys.isEmpty()) {
            TextView h=text(s(items.isEmpty()?empty:empty_topics),15,muted,false); pad(h,20,24); body.addView(h); return;
        }
        GridView grid=new GridView(this);
        grid.setId(android.R.id.list);
        grid.setNumColumns(GridView.AUTO_FIT);
        grid.setColumnWidth(dp(136));
        grid.setHorizontalSpacing(dp(8)); grid.setVerticalSpacing(dp(8));
        grid.setVerticalScrollBarEnabled(false);
        pad(grid,10,2);
        add(body,grid,BOTH,0,1);
        Map<String,Item> covers=new HashMap<>();
        Set<String> used=new HashSet<>();
        for(String key:keys) {
            List<Item> group=groups.get(key);
            Item cover=group.stream().filter(i->!used.contains(Curator.identity(i))).findFirst().orElse(group.get(0));
            used.add(Curator.identity(cover));
            covers.put(key,cover);
        }
        grid.setAdapter(new BaseAdapter() {
            public int getCount(){return keys.size();}
            public String getItem(int n){return keys.get(n);}
            public long getItemId(int n){return n;}
            public View getView(int n,View reuse,ViewGroup p) {
                LinearLayout cell=(LinearLayout)reuse;
                if(cell==null) {
                    cell=box(false);
                    ImageView tile=new ImageView(MainActivity.this);
                    tile.setScaleType(ImageView.ScaleType.CENTER_CROP);
                    shape(tile,wash,6);
                    add(cell,tile,BOTH,140,0);
                    LinearLayout footer=box(true);
                    pad(footer,3,7);
                    TextView name=text("",15,ink,true);
                    name.setSingleLine(); name.setEllipsize(TextUtils.TruncateAt.END);
                    add(footer,name,0,WRAP,1);
                    gap(footer,6);
                    footer.addView(text("",14,muted,false));
                    cell.addView(footer);
                }
                String key=keys.get(n);
                List<Item> group=groups.get(key);
                thumb((ImageView)cell.getChildAt(0),covers.get(key),384);
                LinearLayout footer=(LinearLayout)cell.getChildAt(1);
                ((TextView)footer.getChildAt(0)).setText(key);
                ((TextView)footer.getChildAt(2)).setText(String.valueOf(group.size()));
                return cell;
            }
        });
        grid.setOnItemClickListener((a,v,n,id)->{
            String key=keys.get(n);
            int kind=tab;
            select(key,i->!i.hidden && (kind==1?i.month.equals(key):kind==2?i.folder.equals(key):inTopic(i,key)));
        });
    }
    private boolean inTopic(Item i,String key) {
        String tags=((i.labels==null?"":i.labels)+" "+i.note).trim();
        if(i.screenshot && key.equals(s(screens))) return true;
        if(tags.isEmpty() && !i.screenshot && i.labels!=null && key.equals(s(unsorted))) return true;
        return Arrays.asList(tags.split("\\s+")).contains(key);
    }

    private void row(LinearLayout panel,int label,String extra,Runnable run) {
        LinearLayout line=box(true);
        pad(line,0,14);
        int image=label==screens?R.drawable.ic_screen:label==big?R.drawable.ic_video:
            label==hidden?R.drawable.ic_hidden:label==configure?R.drawable.ic_sliders:
            label==batch?R.drawable.ic_spark:label==result?R.drawable.ic_photos:R.drawable.ic_albums;
        add(line,icon(image,label==batch?ice:ink,21),21,21,0);
        gap(line,12);
        add(line,text(s(label),16,ink,false),0,WRAP,1);
        TextView value=text(extra,14,muted,false);
        value.setMaxWidth(getResources().getDisplayMetrics().widthPixels/2);
        value.setSingleLine(); value.setEllipsize(TextUtils.TruncateAt.END);
        line.addView(value);
        gap(line,8);
        add(line,icon(R.drawable.ic_next,muted,16),16,16,0);
        click(line,run);
        panel.addView(line);
    }

    private void organize() {
        LinearLayout panel=scroll(body);
        Map<String,List<Item>> hashes=new LinkedHashMap<>();
        int shots=0,archived=0,captions=0;
        long videoSize=0;
        for(Item i:items) {
            if(i.hidden) {archived++; continue;}
            if(i.screenshot) shots++;
            if(i.video) videoSize+=i.bytes;
            if(!i.caption.isEmpty()) captions++;
            if(i.hash!=null) hashes.computeIfAbsent(i.hash,k->new ArrayList<>()).add(i);
        }
        List<List<Item>> groups=new ArrayList<>();
        List<Item> copies=new ArrayList<>();
        long bytes=0;
        for(List<Item> g:hashes.values()) if(g.size()>1) {
            g.sort(Comparator.comparingInt((Item i)->i.favorite?0:i.screenshot?2:1));
            groups.add(g);
            copies.addAll(g.subList(1,g.size()));
            bytes+=g.get(0).bytes*(g.size()-1);
        }
        if(orbit) {
            new OrbitReview(this).show(panel,groups,archived);
        } else classicReview(panel,groups,copies,bytes);
        title(panel,s(manage));
        if(!orbit)row(panel,similar,s(count,curator.bursts.size()),()->{momentTab=3;go(3);});
        row(panel,screens,s(count,shots),()->select(s(screens),i->!i.hidden && i.screenshot));
        row(panel,big,size(videoSize),()->select(s(big),i->!i.hidden && i.video));
        row(panel,hidden,s(count,archived),()->select(s(hidden),i->i.hidden));
        title(panel,s(ai));
        row(panel,configure,prefs.getString("model",""),this::configure);
        row(panel,batch,"",this::batch);
        row(panel,result,s(count,captions),()->select(s(result),i->!i.hidden && !i.caption.isEmpty()));
        gap(panel,16);
    }
    private void classicReview(LinearLayout panel,List<List<Item>> groups,List<Item> copies,long bytes) {
        LinearLayout hero=box(false);
        pad(hero,0,10);
        panel.addView(hero);
        hero.addView(text(s(review),18,ink,true)); gap(hero,7);
        hero.addView(text(checking?s(dupcheck):groups.isEmpty()?s(badHash?dup_fail:no_dupes):s(dupinfo,groups.size(),size(bytes)),14,muted,false));
        if(!checking && !groups.isEmpty()) {
            gap(hero,15);
            LinearLayout line=box(true);
            for(int j=0;j<Math.min(2,groups.size());j++) {
                ImageView v=new ImageView(this);
                shape(v,tint,10); v.setScaleType(ImageView.ScaleType.CENTER_CROP);
                thumb(v,groups.get(j).get(0),384);
                add(line,v,51,51,0); gap(line,6);
            }
            add(line,new Space(this),0,1,1);
            line.addView(action(s(compare),true,()->duplicates(groups,copies)));
            hero.addView(line);
        }
    }

    private void duplicates(List<List<Item>> groups,List<Item> copies) {
        LinearLayout outer=box(false);
        pad(outer,18,14);
        ListView list=new ListView(this);
        list.setDivider(null);
        list.setAdapter(new BaseAdapter() {
            public int getCount(){ return groups.size(); }
            public List<Item> getItem(int p){ return groups.get(p); }
            public long getItemId(int p){return p;}
            public View getView(int pos,View reuse,ViewGroup parent) {
                List<Item> g=getItem(pos);
                LinearLayout line=box(true); pad(line,0,9);
                ImageView pic=new ImageView(MainActivity.this);
                pic.setScaleType(ImageView.ScaleType.CENTER_CROP);
                shape(pic,wash,12); thumb(pic,g.get(0),384);
                add(line,pic,64,64,0); gap(line,12);
                LinearLayout name=box(false);
                name.addView(text(s(groupcount,g.size()),16,ink,true));
                TextView info=text(size(g.get(0).bytes)+"  ·  "+g.get(0).name,13,muted,false);
                info.setSingleLine(); info.setEllipsize(TextUtils.TruncateAt.END);
                name.addView(info); add(line,name,0,WRAP,1);
                line.addView(text(" ›",20,accent,true));
                return line;
            }
        });
        add(outer,list,BOTH,Math.min(310,groups.size()*86),0);
        outer.addView(text(s(foldhelp),14,muted,false));
        AlertDialog d=new AlertDialog.Builder(this).setTitle(review).setView(outer).setNegativeButton(cancel,null)
            .setPositiveButton(fold,(a,b)->{
                db.setHidden(copies,true);
                render(); toast(s(folded,copies.size()));
            }).create();
        list.setOnItemClickListener((a,v,pos,id)->{
            d.dismiss(); String hash=groups.get(pos).get(0).hash;
            select(s(same),i->!i.hidden && hash.equals(i.hash));
        });
        d.show();
    }

    void open(Item i) {
        try {
            Intent view=new Intent(Intent.ACTION_VIEW).setDataAndType(i.uri,getContentResolver().getType(i.uri));
            startActivity(view.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
        } catch(Exception e) { toast(s(unavailable)); }
    }
    private void detailAction(LinearLayout row,int drawable,int label,boolean marked,Runnable run) {
        LinearLayout control=box(false);
        control.setGravity(Gravity.CENTER);
        int color=marked?accent:ink;
        add(control,icon(drawable,color,24),24,24,0);
        gap(control,6);
        add(control,text(s(label),13,color,marked),WRAP,WRAP,0);
        shape(control,Color.TRANSPARENT,14);
        click(control,run);
        add(row,control,0,72,1);
    }

    void detail(Item i) {detail(i,null);}
    void detail(Item i,ImageView origin) {
        if(preview!=null)preview.dismiss();
        preview=new PhotoViewer(this,i,origin);
        preview.show();
    }
    LinearLayout suggestions(Item item) {
        LinearLayout panel=box(false);
        pad(panel,20,8);
        panel.addView(text(s(suggest),19,ink,true));
        gap(panel,12);
        Curator.Group event=curator.byEvent.get(item.key);
        if(event!=null) {
            List<Item> story=curator.highlights(event.items,16);
            if(story.size()>1) {
                panel.addView(action(s(play_story)+"  ·  "+event.title,true,()->play(event.title,story)));
                gap(panel,10);
            }
        }
        String place=curator.places.get(item.key);
        List<Item> related=new ArrayList<>();
        for(Item candidate:items) {
            if(candidate==item || candidate.hidden)continue;
            if(place!=null?place.equals(curator.places.get(candidate.key)):
                candidate.analysis!=null && item.analysis!=null && candidate.analysis.alike(item.analysis))
                related.add(candidate);
        }
        if(!related.isEmpty()) {
            panel.addView(text(place!=null?place:s(similar),15,muted,false));
            gap(panel,8);
            LinearLayout row=box(true);
            int count=Math.min(4,related.size());
            for(int n=0;n<count;n++) {
                Item target=related.get(n);
                ImageView tile=new ImageView(this);
                tile.setScaleType(ImageView.ScaleType.CENTER_CROP);
                tile.setContentDescription(target.name);
                thumb(tile,target,384);
                click(tile,()->detail(target));
                if(n>0)gap(row,2);
                add(row,tile,0,86,1);
            }
            panel.addView(row);
            gap(panel,12);
        }
        new Moments(this).controls(panel,item);
        panel.addView(action(s(single),false,()->{
            if(vision==null)configure();
            else confirm(Collections.singletonList(item));
        }));
        return panel;
    }
    LinearLayout information(Item i) {
        LinearLayout panel=box(false);
        pad(panel,20,12);
        panel.addView(text(i.name,18,ink,true));
        gap(panel,3);
        panel.addView(text(i.day+"  ·  "+size(i.bytes)+"  ·  "+i.folder,13,muted,false));
        gap(panel,6);
        LinearLayout place=box(true);
        add(place,icon(R.drawable.ic_pin,muted,20),20,20,0);
        gap(place,8);
        add(place,text(curator.places.getOrDefault(i.key,s(add_place)),15,ink,false),0,WRAP,1);
        add(place,icon(R.drawable.ic_next,muted,18),18,18,0);
        click(place,()->editPlace(i));
        add(panel,place,BOTH,48,0);
        gap(panel,8);
        panel.addView(text(i.labels==null?s(pending):i.labels.isEmpty()?s(unknown):i.labels,14,muted,false));
        if(i.video) panel.addView(text(s(vid_note),12,muted,false));
        gap(panel,6);
        new Moments(this).controls(panel,i);
        if(!i.note.isEmpty()) panel.addView(text(i.note,15,accent,false));
        if(!i.caption.isEmpty()) panel.addView(text(i.caption,15,ink,false));
        gap(panel,10);
        LinearLayout row=box(true);
        panel.addView(row);
        detailAction(row,R.drawable.ic_heart,i.favorite?unstar:star,i.favorite,()->{
            i.favorite=!i.favorite;
            db.save(i,"favorite",i.favorite?"1":"0");
            preview.dismiss();
            render();
        });
        detailAction(row,R.drawable.ic_tag,note,false,()->edit(i));
        detailAction(row,R.drawable.ic_hidden,i.hidden?restore:hide,false,()->{
            i.hidden=!i.hidden;
            db.save(i,"hidden",i.hidden?"1":"0");
            preview.dismiss();
            render();
        });
        detailAction(row,R.drawable.ic_spark,single,false,()->{
            if(vision==null) {configure(); return;}
            confirm(Collections.singletonList(i));
        });
        return panel;
    }

    private void editPlace(Item i) {
        LinearLayout form=box(false);
        pad(form,20,12);
        EditText val=field(form,s(location_prompt),curator.places.getOrDefault(i.key,""));
        val.selectAll();
        new AlertDialog.Builder(this).setTitle(location_prompt).setView(form).setNegativeButton(cancel,null)
            .setPositiveButton(save,(d,w)->{
                prefs.edit().putString("place:"+i.key,val.getText().toString().trim()).apply();
                render();
                preview.showInfo();
            }).show();
    }

    EditText field(LinearLayout form,String hint,String value) {
        EditText input=new EditText(this);
        input.setSingleLine(true); input.setHint(hint); input.setText(value); input.setTextSize(15);
        input.setTextColor(ink); input.setHintTextColor(muted);
        add(form,input,BOTH,56,0);
        return input;
    }
    private void edit(Item i) {
        LinearLayout form=box(false); pad(form,20,12);
        EditText val=field(form,s(taghint),i.note);
        new AlertDialog.Builder(this).setTitle(note).setView(form).setNegativeButton(cancel,null)
            .setPositiveButton(save,(d,w)->{
                i.note=val.getText().toString().trim();
                db.save(i,"note",i.note);
                preview.dismiss(); render(); detail(i);
            }).show();
    }

    void configure() {
        LinearLayout form=box(false); pad(form,20,12);
        form.addView(text(s(connect),14,muted,false));
        EditText url=field(form,s(endpoint),prefs.getString("url",""));
        url.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);
        EditText modelName=field(form,s(model),prefs.getString("model",""));
        EditText token=field(form,s(apikey),"");
        token.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
        token.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        token.setSaveEnabled(false);
        ScrollView scroll=new ScrollView(this); scroll.addView(form);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle(configure).setView(scroll)
            .setPositiveButton(save,null).setNegativeButton(cancel,null)
            .setNeutralButton(clear,(a,b)->{
                prefs.edit().remove("url").remove("model").apply(); vision=null; render();
            }).show();
        dialog.getButton(-1).setOnClickListener(v->{
            String base=url.getText().toString().trim(), name=modelName.getText().toString().trim();
            try {
                vision=new Vision(base,name,token.getText().toString());
                prefs.edit().putString("url",base).putString("model",name).apply();
                dialog.dismiss(); render();
            } catch(Exception e) { url.setError(s(invalid)); }
        });
    }
    private void batch() {
        if(remote) {toast(remoteProgress);return;}
        if(vision==null){configure();return;}
        List<Item> list=new ArrayList<>();
        if(checking) {toast(s(dupcheck));return;}
        Set<String> seen=new HashSet<>();
        for(Item i:items) if(!i.hidden && i.hash!=null && !i.caption.isEmpty()) seen.add(i.hash);
        for(Item i:items) if(!i.hidden && i.caption.isEmpty() && (i.hash==null || seen.add(i.hash))) list.add(i);
        if(list.isEmpty()){toast(s(no_pending));return;}
        int n=list.size();
        if(n<=10){confirm(list);return;}
        String[] choices=n<=50?new String[]{s(recent,10),s(remaining,n)}:
            new String[]{s(recent,10),s(recent,50),s(remaining,n)};
        new AlertDialog.Builder(this).setTitle(batch).setItems(choices,(d,k)->
            confirm(new ArrayList<>(list.subList(0,k==choices.length-1?n:k==0?10:50)))).show();
    }
    private void confirm(List<Item> list) {
        if(remote){toast(remoteProgress);return;}
        Vision client=vision;
        new AlertDialog.Builder(this).setTitle(confirm)
            .setMessage(s(notice,client.endpoint.toString(),list.size(),client.model))
            .setNegativeButton(cancel,null).setPositiveButton(send,(a,b)->{
                if(preview!=null) preview.dismiss();
                remote=true; stop=false;
                remoteProgress=s(api_progress,0,list.size()); showProgress(remoteProgress);
                requests.execute(()->describe(client,list));
            }).show();
    }
    private void describe(Vision client,List<Item> list) {
        int count=0;
        String error=null;
        for(Item i:list) {
            if(stop || !active) break;
            try {
                List<Bitmap> frames=db.frames(i,640);
                if(stop || !active) break;
                String value=client.describe(frames);
                db.save(i,"caption",value); i.caption=value;
                int n=++count;
                runOnUiThread(()->{
                    for(Item current:items) if(current.key.equals(i.key)) current.caption=value;
                    remoteProgress=s(api_progress,n,list.size());
                    if(!stop) status.setText(remoteProgress);
                });
            } catch(Exception ex) {
                error=s(api_error);
                if(String.valueOf(ex.getMessage()).matches("HTTP [0-9]{3}")) error+=" "+ex.getMessage();
                break;
            }
        }
        boolean success=count==1 && list.size()==1;
        String msg=error==null?s(complete,count):error;
        runOnUiThread(()->{
            remote=false;
            if(!active) return;
            render(); toast(msg);
            if(success && !stop && items.contains(list.get(0))) detail(list.get(0));
        });
    }
}
