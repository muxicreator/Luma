package studio.luma.album;

import android.app.AlertDialog;
import android.graphics.Bitmap;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;
import java.util.*;
import studio.luma.album.Curator.Group;
import studio.luma.album.Library.Item;
import static studio.luma.album.R.string.*;
import static studio.luma.album.Screen.*;

final class Moments {
    final MainActivity a;
    final Curator c;
    final int mode;
    final Map<Group,Item> covers=new IdentityHashMap<>();
    Moments(MainActivity activity) {a=activity;c=a.curator;mode=a.momentTab;}
    void show() {
        a.tabs(a.body,new int[]{highlights,portraits,events,bursts},mode,n->{
            a.momentTab=n;
            a.body.removeViewAt(1);
            new Moments(a).groups();
            a.arrive(a.body.getChildAt(1));
        });
        groups();
    }
    private void groups() {
        List<Group> groups=mode==0?c.stories:mode==1?c.people:mode==2?c.events:c.bursts;
        if(mode==0) {
            Set<String> used=new HashSet<>();
            for(Group group:groups) {
                Item cover=Collections.max(group.items,Comparator.comparingInt(i->Curator.rank(i)
                    +(c.places.containsKey(i.key)?20:0)-(used.contains(Curator.identity(i))?200:0)));
                covers.put(group,cover);
                used.add(Curator.identity(cover));
            }
        }
        ListView list=new ListView(a);
        list.setId(android.R.id.list);
        a.pad(list,mode==0?0:12,2); list.setDivider(null); list.setDividerHeight(a.dp(mode==0?3:8));
        list.setVerticalScrollBarEnabled(false);
        if(groups.isEmpty() || mode==1 || mode==3) {
            int msg=groups.isEmpty()?(a.indexing?working:new int[]{empty_story,empty_people,empty_event,empty_burst}[mode]):
                mode==1?person_info:burst_explain;
            TextView note=a.text(a.s(msg),14,a.muted,false);
            a.pad(note,6,8); list.addHeaderView(note,null,false);
        }
        a.add(a.body,list,BOTH,0,1);
        list.setAdapter(new BaseAdapter(){
            public int getCount(){return groups.size();}
            public Group getItem(int n){return groups.get(n);}
            public long getItemId(int n){return n;}
            public View getView(int n,View old,ViewGroup parent) {
                Group g=groups.get(n);
                return mode==0?story(g):line(g);
            }
        });
    }
    private ImageView image(Item i,int radius) {
        ImageView img=new ImageView(a);
        img.setScaleType(ImageView.ScaleType.CENTER_CROP);
        a.shape(img,a.wash,radius); a.thumb(img,i,384);
        return img;
    }
    private View story(Group g) {
        FrameLayout panel=new FrameLayout(a);
        panel.setLayoutParams(new AbsListView.LayoutParams(BOTH,a.dp(230)));
        panel.setBackgroundColor(a.wash);
        Item cover=covers.get(g);
        ImageView photo=new ImageView(a);
        photo.setScaleType(ImageView.ScaleType.CENTER_CROP);
        a.thumb(photo,cover,800);
        panel.addView(photo,new FrameLayout.LayoutParams(BOTH,BOTH));
        View shade=new View(a);
        shade.setBackground(new android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
            new int[]{0,0,0xad000000}));
        panel.addView(shade,new FrameLayout.LayoutParams(BOTH,BOTH));
        LinearLayout footer=a.box(true);
        a.pad(footer,18,17);
        LinearLayout labels=a.box(false);
        TextView name=a.text(g.title,21,WHITE,true);
        name.setMaxLines(2);
        name.setEllipsize(TextUtils.TruncateAt.END);
        labels.addView(name);
        a.gap(labels,4);
        labels.addView(a.text(a.s(story_meta,g.items.get(0).day.substring(0,10),g.items.size()),13,0xe6ffffff,false));
        a.add(footer,labels,0,WRAP,1);
        a.gap(footer,8);
        ImageView play=a.button(R.drawable.ic_play,watch,0xff242326,()->a.play(g.title,g.items));
        a.shape(play,0xf5ffffff,24);
        a.add(footer,play,48,48,0);
        panel.addView(footer,new FrameLayout.LayoutParams(BOTH,WRAP,Gravity.BOTTOM));
        a.click(panel,()->open(g));
        return panel;
    }
    private View line(Group g) {
        LinearLayout card=a.box(false);
        a.pad(card,6,8);
        LinearLayout line=a.box(true);
        Item i=g.items.get(0);
        ImageView tile=mode==1?portrait(g):image(i,12);
        a.add(line,tile,72,72,0); a.gap(line,12);
        LinearLayout info=a.box(false);
        String label=mode==3?a.s(best)+"  ·  "+i.name:g.title;
        TextView name=a.text(label,16,a.ink,true);
        name.setSingleLine(); name.setEllipsize(TextUtils.TruncateAt.END); info.addView(name);
        info.addView(a.text(a.s(group_meta,i.day.substring(0,10),g.items.size()),13,a.muted,false));
        if(mode==3) info.addView(a.text(a.s(score,i.analysis.score),14,a.accent,true));
        a.add(line,info,0,WRAP,1);
        if(mode!=3) line.addView(a.action(a.s(mode==1?edit_group:rename),false,()->{
            if(mode==1) manage(g); else rename(g,false);
        }));
        else a.add(line,a.icon(R.drawable.ic_next,a.muted,20),20,20,0);
        card.addView(line);
        if(mode==3) {
            a.gap(card,12);
            HorizontalScrollView h=new HorizontalScrollView(a);
            LinearLayout strip=a.box(true);
            for(int n=0;n<Math.min(10,g.items.size());n++) {
                Item shot=g.items.get(n);
                ImageView pic=image(shot,9);
                a.add(strip,pic,68,68,0); a.gap(strip,5);
                pic.setOnClickListener(v->a.detail(shot,pic));
            }
            h.addView(strip);card.addView(h);
        }
        a.click(card,()->open(g));
        return card;
    }
    private ImageView portrait(Group g) {
        ImageView tile=new ImageView(a); a.shape(tile,a.wash,40);
        tile.setScaleType(ImageView.ScaleType.CENTER_CROP);
        Item item=g.items.get(0);
        Analysis.Portrait p=item.analysis.faces.stream().filter(face->face.person.equals(g.id)).findFirst().get();
        String key="face:"+item.key+g.id;
        Bitmap cached=a.cache.get(key);
        if(cached!=null) tile.setImageBitmap(cached);
        else a.images.execute(()->{
            try {
                if(!tile.isAttachedToWindow() && c!=a.curator)return;
                List<Bitmap> frames=a.db.frames(item,896);
                Bitmap b=frames.get(Math.min(p.frame,frames.size()-1));
                int w=b.getWidth(),h=b.getHeight();
                int edge=Math.max(1,(int)(Math.min(1,p.side*1.38)*Math.min(w,h)));
                int x=Math.max(0,Math.min(w-edge,(int)(p.x*w)-edge/2));
                int y=Math.max(0,Math.min(h-edge,(int)(p.y*h)-edge/2));
                Bitmap crop=Bitmap.createScaledBitmap(Bitmap.createBitmap(b,x,y,edge,edge),180,180,true);
                a.cache.put(key,crop);
                a.runOnUiThread(()->tile.setImageBitmap(crop));
            } catch(Exception ignored){}
        });
        return tile;
    }
    void open(Group g) {
        Set<String> keys=new HashSet<>();
        for(Item i:g.items) keys.add(i.key);
        a.select(g.title,i->!i.hidden && keys.contains(i.key));
    }
    private void rename(Group g,boolean person) {
        LinearLayout form=a.box(false); a.pad(form,20,10);
        EditText name=a.field(form,a.s(person?person_hint:name_event),g.title);
        name.selectAll();
        new AlertDialog.Builder(a).setTitle(person?person_prompt:set_title).setView(form)
            .setPositiveButton(save,(d,w)->{
                String value=name.getText().toString().trim();
                if(value.isEmpty()){a.toast(a.s(empty_name));return;}
                a.prefs.edit().putString((person?"person:":"")+g.id,value).apply();
                a.render();
            }).setNegativeButton(cancel,null).show();
    }
    void manage(Group group) {
        String[] actions=c.people.size()>1?new String[]{a.s(rename),a.s(merge)}:new String[]{a.s(rename)};
        new AlertDialog.Builder(a).setTitle(group.title).setItems(actions,(d,n)->{
            if(n==0){rename(group,true);return;}
            if(a.indexing){a.toast(a.s(face_wait));return;}
            List<Group> others=new ArrayList<>(c.people);
            others.remove(group);
            new AlertDialog.Builder(a).setTitle(select_one).setItems(others.stream().map(g->g.title).toArray(String[]::new),(b,k)->{
                Group target=others.get(k);
                if(group.items.stream().anyMatch(i->Curator.has(i,target.id))){a.toast(a.s(overlap));return;}
                new AlertDialog.Builder(a).setMessage(a.s(confirm_merge,group.title,group.items.size(),target.title))
                    .setPositiveButton(merge,(dialog,pos)->move(group.items,group.id,target.id))
                    .setNegativeButton(cancel,null).show();
            }).show();
        }).show();
    }
    void move(List<Item> items,String from,String to) {
        for(Item i:items) {
            for(Analysis.Portrait p:i.analysis.faces) if(p.person.equals(from)) p.person=to;
            a.db.save(i,"analysis",i.analysis.encode());
        }
        a.momentTab=1; a.go(3);
    }
    void controls(LinearLayout panel,Item i) {
        if(i.analysis==null)return;
        Group g=c.byBurst.get(i.key);
        if(g!=null) {
            Analysis r=i.analysis;
            String summary=a.s(quality,r.detail,r.light)+(r.expression>=0?"   "+a.s(face_score,r.expression):"");
            panel.addView(a.text(summary,14,a.muted,false));a.gap(panel,6);
            if(c.isPick(i)) panel.addView(a.text("★  "+a.s(best)+"  ·  "+a.s(score,r.score),16,a.accent,true));
            else panel.addView(a.action(a.s(switch_best)+"  ·  "+a.s(score,r.score),false,()->{
                a.prefs.edit().putString(g.id,i.key).apply();
                a.preview.dismiss(); a.render(); a.toast(a.s(preferred));
            }));
            a.gap(panel,8);
        }
        for(Analysis.Portrait face:i.analysis.faces) {
            Group person=c.persons.get(face.person);
            if(person==null)continue;
            panel.addView(a.action(person.title+"  ›",false,()->{
                if(a.indexing){a.toast(a.s(face_wait));return;}
                new AlertDialog.Builder(a).setTitle(person.title).setItems(new String[]{a.s(edit_group),a.s(split)},(dialog,n)->{
                    a.preview.dismiss();
                    if(n==0)manage(person);
                    else new AlertDialog.Builder(a).setMessage(a.s(split_check,person.title))
                        .setPositiveButton(split_ok,(d,w)->move(Collections.singletonList(i),face.person,UUID.randomUUID().toString()))
                        .setNegativeButton(cancel,null).show();
                }).show();
            }));
            a.gap(panel,6);
        }
    }
}
