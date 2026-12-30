package studio.luma.album;

import android.app.AlertDialog;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.text.*;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import studio.luma.album.Library.Item;
import static studio.luma.album.R.string.*;
import static studio.luma.album.Screen.*;

final class Timeline extends BaseAdapter {
    private static final int FEATURE=0, HEADING=1, STRIP=2;
    private static final int[] GROUPS={timeline,places,portraits};
    private static final int[] FILTERS={all,photo,movies,screens,star};
    private record Row(int type,String title,List<Item> items) {}
    private final List<Row> rows=new ArrayList<>();
    private List<Item> matches=Collections.emptyList();
    private String matchedPrompt="";
    private Curator matchedCurator;
    private int revision;
    private final MainActivity a;
    private final ListView list;
    private final EditText input;
    private final FrameLayout dock;
    private final View refraction;
    private final Runnable search=()->refresh(true);
    private final DateTimeFormatter date;
    private Pinch pinch;
    private boolean scrolled,zoomed;

    Timeline(MainActivity host,Parcelable state) {
        a=host;
        date=DateTimeFormatter.ofPattern(a.s(day_pattern));
        FrameLayout stage=new FrameLayout(a) {
            boolean zooming;
            @Override public boolean dispatchTouchEvent(MotionEvent event) {
                if(event.getActionMasked()==MotionEvent.ACTION_DOWN)zoomed=zooming=false;
                pinch.accept(event);
                if(!zooming && pinch.active()) {
                    zooming=true;
                    MotionEvent cancel=MotionEvent.obtain(event);
                    cancel.setAction(MotionEvent.ACTION_CANCEL);
                    super.dispatchTouchEvent(cancel);
                    cancel.recycle();
                }
                return zooming || super.dispatchTouchEvent(event);
            }
        };
        a.add(a.body,stage,BOTH,0,1);
        list=new ListView(a);
        list.setSelector(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        list.setDivider(null);
        list.setVerticalScrollBarEnabled(false);
        list.setClipToPadding(false);
        list.setClipChildren(false);
        list.setPadding(0,0,0,a.dp(92));
        stage.addView(list);
        list.setAdapter(this);

        dock=new FrameLayout(a);
        a.shape(dock,a.surface,32);
        dock.setElevation(a.dp(5));
        FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(BOTH,a.dp(56),Gravity.BOTTOM);
        lp.setMargins(a.dp(18),0,a.dp(18),a.dp(16));
        stage.addView(dock,lp);
        refraction=new View(a) {
            @Override protected void onDraw(Canvas canvas) {
                canvas.translate(-dock.getLeft(),-dock.getTop());
                // Only redraw rows beneath the glass. The toolbar itself is a sibling.
                for(int i=0;i<list.getChildCount();i++) {
                    View child=list.getChildAt(i);
                    if(child.getBottom()<dock.getTop() || child.getTop()>dock.getBottom())continue;
                    int save=canvas.save();
                    canvas.translate(child.getLeft(),child.getTop());
                    child.draw(canvas);
                    canvas.restoreToCount(save);
                }
            }
        };
        if(Build.VERSION.SDK_INT>=31) {
            float radius=a.dp(9);
            refraction.setRenderEffect(RenderEffect.createBlurEffect(radius,radius,Shader.TileMode.CLAMP));
            dock.addView(refraction,new FrameLayout.LayoutParams(BOTH,BOTH));
        }
        LinearLayout bar=a.box(true);
        bar.setPadding(a.dp(5),0,a.dp(5),0);
        GradientDrawable glass=new GradientDrawable();
        glass.setCornerRadius(a.dp(30));
        glass.setColor((a.surface&0xffffff)|(Build.VERSION.SDK_INT>=31?0xc5000000:0xed000000));
        glass.setStroke(Math.max(1,a.dp(1)),a.dark?0x44ffffff:0xb0ffffff);
        bar.setBackground(glass);
        dock.addView(bar,new FrameLayout.LayoutParams(BOTH,BOTH));
        a.add(bar,a.button(R.drawable.ic_spark,assistant_name,a.ice,()->a.go(4)),44,44,0);
        input=new EditText(a);
        input.setId(android.R.id.edit);
        input.setBackground(null);
        input.setPadding(0,0,0,0);
        input.setSingleLine();
        input.setTextSize(15);
        input.setHint(search_prompt);
        input.setHintTextColor(a.muted);
        input.setTextColor(a.ink);
        input.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(240)});
        input.setText(a.prompt);
        input.setSelection(input.length());
        a.add(bar,input,0,BOTH,1);
        ImageView end=a.button(R.drawable.ic_search,find,a.ink,()->{
            if(clearSearch())return;
            input.requestFocus();
            a.getSystemService(InputMethodManager.class).showSoftInput(input,InputMethodManager.SHOW_IMPLICIT);
        });
        a.add(bar,end,44,44,0);
        updateEnd(end);
        input.setOnEditorActionListener((v,id,e)->{
            if(id!=EditorInfo.IME_ACTION_SEARCH && (e==null || e.getKeyCode()!=KeyEvent.KEYCODE_ENTER))return false;
            hideKeyboard();
            input.removeCallbacks(search);
            refresh(true);
            return true;
        });
        input.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s,int start,int count,int after) {}
            public void afterTextChanged(Editable s) {}
            public void onTextChanged(CharSequence text,int start,int before,int count) {
                if(a.prompt.contentEquals(text))return;
                a.prompt=text.toString();
                updateEnd(end);
                input.removeCallbacks(search);
                input.postDelayed(search,text.length()==0?0:180);
            }
        });
        list.setOnScrollListener(new AbsListView.OnScrollListener(){
            public void onScrollStateChanged(AbsListView v,int state) {
                if(state==SCROLL_STATE_TOUCH_SCROLL && input.hasFocus())hideKeyboard();
            }
            public void onScroll(AbsListView v,int first,int count,int total) {
                refraction.invalidate();
                boolean away=first>0 || count>0 && v.getChildAt(0).getTop()<-a.dp(30);
                if(away==scrolled)return;
                scrolled=away;
                float factor=away?.96f:1;
                dock.animate().scaleX(factor).scaleY(factor).translationY(away?a.dp(6):0)
                    .setDuration(210).setInterpolator(EASE).start();
            }
        });
        pinch=new Pinch(stage) {
            @Override void scale(float total,float step,float x,float y) {
                if(!zoomed && (total>1.17f && a.columns==4 || total<.85f && a.columns==3)) {
                    resize(a.columns==4?3:4,(int)y);
                    zoomed=true;
                }
            }
        };
        refresh(false);
        if(state!=null)list.onRestoreInstanceState(state);
    }

    private void updateEnd(ImageView end) {
        end.setImageResource(a.prompt.isEmpty()?R.drawable.ic_search:R.drawable.ic_close);
        end.setImageTintList(android.content.res.ColorStateList.valueOf(a.ink));
        end.setContentDescription(a.s(a.prompt.isEmpty()?find:clear_search));
    }
    private void hideKeyboard() {
        list.requestFocus();
        a.getSystemService(InputMethodManager.class).hideSoftInputFromWindow(input.getWindowToken(),0);
    }
    boolean clearSearch() {
        if(a.prompt.isEmpty())return false;
        input.setText("");
        hideKeyboard();
        return true;
    }
    Parcelable save() {
        input.removeCallbacks(search);
        revision++;
        return list.onSaveInstanceState();
    }

    private List<Item> results(String term,Curator index) {
        Request r=new Request(a,index,term,Collections.emptyList());
        if(r.result.isEmpty()) {
            String[] words=term.toLowerCase(Locale.ROOT).split("\\s+");
            for(Item item:index.all) if(!item.hidden) {
                String text=item.corpus()+" "+index.search(item).toLowerCase(Locale.ROOT);
                if(Arrays.stream(words).allMatch(text::contains))r.result.add(item);
            }
        }
        return r.result;
    }

    void refresh(boolean reset) {
        int ticket=++revision;
        String term=a.prompt.trim();
        Curator index=a.curator;
        if(term.isEmpty()) {
            build(a.items,reset);
        } else if(term.equals(matchedPrompt) && index==matchedCurator) {
            build(matches,reset);
        } else {
            a.images.execute(()->{
                List<Item> found=results(term,index);
                a.runOnUiThread(()->{
                    if(ticket!=revision || a.home!=this || a.isDestroyed() || !term.equals(a.prompt.trim()))return;
                    matchedCurator=index;
                    matchedPrompt=term;
                    matches=found;
                    build(matches,reset);
                });
            });
        }
    }

    private void build(List<Item> source,boolean reset) {
        rows.clear();
        List<Item> visible=new ArrayList<>();
        for(Item item:source) {
            if(item.hidden || a.filter==1 && item.video || a.filter==2 && !item.video ||
                a.filter==3 && !item.screenshot || a.filter==4 && !item.favorite)continue;
            visible.add(item);
        }
        boolean normal=a.prompt.trim().isEmpty() && a.filter==0 && a.grouping==0;
        if(normal && visible.size()>1) {
            Item feature=visible.stream().limit(80).filter(i->!i.video && !i.screenshot)
                .max(Comparator.comparingInt(i->Curator.rank(i)+(a.curator.places.containsKey(i.key)?20:0))).orElse(null);
            if(feature!=null) {
                rows.add(new Row(FEATURE,"",Collections.singletonList(feature)));
                visible.remove(feature);
            }
        }
        Map<String,List<Item>> groups=new LinkedHashMap<>();
        if(!a.prompt.trim().isEmpty()) {
            groups.put(a.s(found,visible.size()),visible);
        } else for(Item item:visible) {
            if(a.grouping==2 && item.analysis!=null && !item.analysis.faces.isEmpty()) {
                Set<String> people=new LinkedHashSet<>();
                for(Analysis.Portrait face:item.analysis.faces)people.add(face.person);
                for(String id:people)groups.computeIfAbsent(id,k->new ArrayList<>()).add(item);
            } else {
                String key=switch(a.grouping) {
                    case 1 -> a.curator.places.getOrDefault(item.key,a.s(other_place));
                    case 2 -> a.s(ungrouped);
                    default -> item.day.substring(0,10);
                };
                groups.computeIfAbsent(key,k->new ArrayList<>()).add(item);
            }
        }
        if(groups.isEmpty())groups.put(a.s(a.items.isEmpty()?empty:none),visible);
        for(Map.Entry<String,List<Item>> entry:groups.entrySet()) {
            List<Item> group=entry.getValue();
            String title=entry.getKey();
            if(!group.isEmpty() && a.prompt.trim().isEmpty()) {
                if(a.grouping==0)title=date.format(Curator.date(group.get(0)));
                else if(a.grouping==2 && a.curator.persons.containsKey(title))title=a.curator.persons.get(title).title;
            }
            rows.add(new Row(HEADING,title,group));
            for(int j=0;j<group.size();j+=a.columns)
                rows.add(new Row(STRIP,"",group.subList(j,Math.min(j+a.columns,group.size()))));
        }
        notifyDataSetChanged();
        if(reset)list.setSelection(0);
        refraction.invalidate();
    }

    void resize(int columns,int y) {
        int first=list.getFirstVisiblePosition();
        if(y==0 && first>0)y=list.getHeight()/2;
        int pos=list.pointToPosition(list.getWidth()/2,y);
        View anchor=list.getChildAt(pos-first);
        int top=anchor==null?0:anchor.getTop();
        Item item=pos>=0 && pos<rows.size() && rows.get(pos).type==STRIP?rows.get(pos).items.get(0):null;
        Map<Item,Rect> before=new IdentityHashMap<>();
        tiles((tile,key)->before.put(key,bounds(tile)));

        a.columns=columns;
        a.prefs.edit().putInt("columns",columns).apply();
        refresh(false);
        if(item!=null)for(int j=0;j<rows.size();j++) {
            if(rows.get(j).type==STRIP && rows.get(j).items.contains(item)) {
                list.setSelectionFromTop(j,top);
                break;
            }
        }
        list.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override public boolean onPreDraw() {
                list.getViewTreeObserver().removeOnPreDrawListener(this);
                tiles((tile,key)->{
                    Rect from=before.get(key),to=bounds(tile);
                    if(from==null || to.isEmpty())return;
                    tile.setPivotX(0); tile.setPivotY(0);
                    tile.setTranslationX(from.left-to.left);
                    tile.setTranslationY(from.top-to.top);
                    tile.setScaleX((float)from.width()/to.width());
                    tile.setScaleY((float)from.height()/to.height());
                    tile.animate().translationX(0).translationY(0).scaleX(1).scaleY(1)
                        .setDuration(265).setInterpolator(EASE).start();
                });
                return true;
            }
        });
    }

    private Rect bounds(View tile) {
        Rect rect=new Rect(0,0,tile.getWidth(),tile.getHeight());
        list.offsetDescendantRectToMyCoords(tile,rect);
        return rect;
    }

    private void tiles(java.util.function.BiConsumer<View,Item> action) {
        for(int j=0;j<list.getChildCount();j++) {
            if(!(list.getChildAt(j) instanceof LinearLayout row))continue;
            for(int k=0;k<row.getChildCount();k++) {
                View tile=row.getChildAt(k);
                if(tile.getVisibility()==View.VISIBLE && tile.getTag() instanceof Item key)action.accept(tile,key);
            }
        }
    }

    @Override public int getViewTypeCount(){return 3;}
    @Override public int getItemViewType(int pos){return rows.get(pos).type;}
    @Override public int getCount(){return rows.size();}
    @Override public Row getItem(int pos){return rows.get(pos);}
    @Override public long getItemId(int pos){return pos;}
    @Override public boolean areAllItemsEnabled(){return false;}
    @Override public boolean isEnabled(int pos){return false;}
    @Override public View getView(int pos,View old,ViewGroup parent) {
        Row row=rows.get(pos);
        return switch(row.type) {
            case FEATURE -> hero(row.items.get(0),parent.getWidth());
            case HEADING -> heading(row.title,pos<=1);
            default -> strip(row.items,(LinearLayout)old,parent.getWidth());
        };
    }

    private View hero(Item item,int width) {
        FrameLayout hero=new FrameLayout(a);
        int height=Math.min(a.dp(310),Math.max(a.dp(180),Math.round(width*(a.dark?.76f:.59f))));
        hero.setLayoutParams(new AbsListView.LayoutParams(BOTH,height));
        ImageView pic=new ImageView(a);
        pic.setScaleType(ImageView.ScaleType.CENTER_CROP);
        pic.setBackgroundColor(a.wash);
        pic.setContentDescription(item.name);
        a.thumb(pic,item,1200);
        hero.addView(pic);
        LinearLayout meta=a.box(false);
        meta.setGravity(Gravity.BOTTOM);
        meta.setPadding(a.dp(20),0,a.dp(20),a.dp(16));
        meta.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{0,0x86000000}));
        String place=a.curator.places.get(item.key);
        String time=item.day.substring(11);
        if(rows.size()>1 && !date.format(Curator.date(item)).equals(rows.get(1).title))
            time=date.format(Curator.date(item))+"  "+time;
        TextView caption=a.text(place==null?time:place+"  ·  "+time,16,WHITE,true);
        caption.setSingleLine();
        caption.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        meta.addView(caption);
        hero.addView(meta,new FrameLayout.LayoutParams(BOTH,a.dp(72),Gravity.BOTTOM));
        a.click(hero,()->a.detail(item,pic));
        return hero;
    }
    private View heading(String label,boolean first) {
        LinearLayout line=a.box(true);
        line.setPadding(a.dp(17),a.dp(6),a.dp(8),a.dp(4));
        TextView title=a.text(label,17,a.ink,true);
        title.setSingleLine();
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setMinHeight(a.dp(44));
        a.add(line,title,0,WRAP,1);
        if(first) {
            if(a.prompt.trim().isEmpty()) {
                TextView group=a.text(a.s(GROUPS[a.grouping])+"  \u2304",14,a.muted,false);
                a.pad(group,10,0);
                group.setMinHeight(a.dp(44));
                a.click(group,()->options(GROUPS,a.grouping,grouping,n->a.grouping=n));
                line.addView(group);
            }
            Runnable select=()->options(FILTERS,a.filter,type_filter,n->a.filter=n);
            if(a.filter==0)a.add(line,a.button(R.drawable.ic_sliders,type_filter,a.muted,select),44,44,0);
            else {
                TextView filter=a.text(a.s(FILTERS[a.filter]),14,a.ink,true);
                a.pad(filter,8,0);
                a.click(filter,select);
                a.add(line,filter,WRAP,44,0);
            }
        }
        return line;
    }
    private void options(int[] ids,int current,int title,java.util.function.IntConsumer choose) {
        String[] names=Arrays.stream(ids).mapToObj(id->a.s(id)).toArray(String[]::new);
        new AlertDialog.Builder(a).setTitle(title).setSingleChoiceItems(names,current,(d,n)->{
            d.dismiss();
            choose.accept(n);
            refresh(true);
            a.arrive(list);
        }).show();
    }

    private LinearLayout strip(List<Item> items,LinearLayout line,int width) {
        int gap=Math.max(2,Math.round(1.5f*a.getResources().getDisplayMetrics().density));
        int side=(width-gap*(a.columns-1))/a.columns;
        if(line==null || line.getChildCount()!=a.columns) {
            line=a.box(true);
            line.setClipChildren(false);
            line.setClipToPadding(false);
            line.setPadding(0,0,0,gap);
            for(int j=0;j<a.columns;j++) {
                FrameLayout cell=new FrameLayout(a);
                ImageView image=new ImageView(a);
                image.setScaleType(ImageView.ScaleType.CENTER_CROP);
                image.setBackgroundColor(a.wash);
                cell.addView(image);
                TextView badge=a.text("",11,WHITE,true);
                badge.setShadowLayer(5,0,1,Color.BLACK);
                a.pad(badge,6,5);
                cell.addView(badge,new FrameLayout.LayoutParams(WRAP,WRAP,Gravity.BOTTOM|Gravity.END));
                LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,BOTH,1);
                if(j>0)lp.leftMargin=gap;
                line.addView(cell,lp);
            }
        }
        line.setLayoutParams(new AbsListView.LayoutParams(BOTH,side+gap));
        for(int j=0;j<a.columns;j++) {
            FrameLayout cell=(FrameLayout)line.getChildAt(j);
            cell.setVisibility(j<items.size()?View.VISIBLE:View.INVISIBLE);
            if(j>=items.size())continue;
            Item item=items.get(j);
            cell.setTag(item);
            cell.animate().cancel();
            cell.setTranslationX(0);cell.setTranslationY(0);
            cell.setScaleX(1);cell.setScaleY(1);
            ImageView pic=(ImageView)cell.getChildAt(0);
            pic.setContentDescription(item.name);
            a.thumb(pic,item,384);
            TextView badge=(TextView)cell.getChildAt(1);
            badge.setText((item.favorite?"\u2665 ":"")+(item.video?item.time():""));
            a.click(cell,()->a.detail(item,pic));
        }
        return line;
    }
}
