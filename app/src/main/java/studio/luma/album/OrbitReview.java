package studio.luma.album;

import android.app.AlertDialog;
import android.text.format.Formatter;
import android.view.*;
import android.widget.*;
import java.util.*;
import studio.luma.album.Library.Item;
import static studio.luma.album.Screen.*;
import static studio.luma.album.R.string.*;

final class OrbitReview {
    private record Pair(Item left,Item right) {}
    private final MainActivity a;
    private final List<Item> snapshot;
    private final Set<Item> selected=new LinkedHashSet<>();
    private AlertDialog dialog;

    OrbitReview(MainActivity a) {this.a=a;snapshot=a.items;}

    void show(LinearLayout panel,List<List<Item>> duplicates,int archived) {
        int videos=0;
        long bytes=0;
        List<Item> soft=new ArrayList<>();
        List<Pair> copies=new ArrayList<>(),bursts=new ArrayList<>(),blur=new ArrayList<>();
        for(Item item:snapshot) {
            if(item.hidden)continue;
            bytes+=item.bytes;
            if(item.video)videos++;
            else if(!item.screenshot && item.analysis!=null && item.analysis.detail<35)soft.add(item);
        }
        soft.sort(Comparator.comparingInt(i->i.analysis.detail));
        for(int j=0;j<soft.size();j+=2)blur.add(new Pair(soft.get(j),j+1<soft.size()?soft.get(j+1):null));
        for(List<Item> group:duplicates)pairs(copies,group);
        for(Curator.Group group:a.curator.bursts)pairs(bursts,group.items);

        LinearLayout stats=a.box(false);
        a.pad(stats,0,10);
        stats.addView(a.text(a.s(library_state),14,a.muted,false));
        TextView size=a.text(Formatter.formatShortFileSize(a,bytes),38,a.ink,false);
        size.setLetterSpacing(-.035f);
        stats.addView(size);
        stats.addView(a.text(a.s(full,snapshot.size()-archived-videos,videos),14,a.accent,false));
        panel.addView(stats);
        a.title(panel,a.s(review_title));
        line(panel,review,copies,a.checking?a.s(dupcheck):a.s(orbit_groups,duplicates.size()),dupe_tip);
        line(panel,similar,bursts,a.s(orbit_groups,a.curator.bursts.size()),burst_tip);
        line(panel,soft_photos,blur,a.s(orbit_count,soft.size()),soft_tip);
        if(a.badHash)panel.addView(a.text(a.s(dup_fail),13,a.muted,false));
    }

    private void pairs(List<Pair> rows,List<Item> group) {
        for(int j=1;j<group.size();j++)rows.add(new Pair(group.get(0),group.get(j)));
    }
    private void line(LinearLayout panel,int label,List<Pair> rows,String count,int hint) {
        LinearLayout line=a.box(true);
        LinearLayout text=a.box(false);
        text.addView(a.text(a.s(label),17,a.ink,false));
        a.gap(text,4);
        boolean checking=label==review && a.checking;
        text.addView(a.text(rows.isEmpty() && !checking?a.s(no_candidates):count,13,a.muted,false));
        a.add(line,text,0,WRAP,1);
        if(!checking && !rows.isEmpty()) {
            Pair sample=rows.get(0);
            a.add(line,a.assistant.orbit.picture(sample.left,10,384),68,66,0);
            if(sample.right!=null) {
                a.gap(line,4);
                a.add(line,a.assistant.orbit.picture(sample.right,10,384),68,66,0);
            }
            a.gap(line,10);
            a.add(line,a.icon(R.drawable.ic_next,a.muted,18),18,18,0);
            a.click(line,()->compare(label,rows,hint));
        }
        a.add(panel,line,BOTH,rows.isEmpty()?69:90,0);
    }
    private void compare(int label,List<Pair> rows,int hint) {
        selected.clear();
        if(label==review)for(Pair pair:rows)if(!pair.right.favorite)selected.add(pair.right);
        LinearLayout panel=a.box(false);
        a.pad(panel,16,4);
        TextView tip=a.text(a.s(hint),14,a.muted,false);
        a.pad(tip,2,10);
        panel.addView(tip);
        ListView list=new ListView(a);
        list.setDivider(null);
        list.setVerticalScrollBarEnabled(false);
        list.setAdapter(new BaseAdapter(){
            public int getCount(){return rows.size();}
            public Pair getItem(int n){return rows.get(n);}
            public long getItemId(int n){return n;}
            public View getView(int n,View reuse,ViewGroup parent){
                Pair pair=getItem(n);
                LinearLayout row=a.box(true);
                row.setGravity(Gravity.TOP);
                tile(row,pair.left,label,label!=soft_photos);
                a.gap(row,7);
                if(pair.right!=null)tile(row,pair.right,label,false);
                else a.add(row,new Space(a),0,1,1);
                return row;
            }
        });
        a.add(panel,list,BOTH,WRAP,0);
        dialog=new AlertDialog.Builder(a).setTitle(label).setView(panel)
            .setNegativeButton(cancel,null).setPositiveButton(hide,null).show();
        dialog.getButton(-1).setOnClickListener(v->confirm());
        update();
    }
    private void tile(LinearLayout parent,Item item,int label,boolean locked) {
        LinearLayout cell=a.box(false);
        ImageView photo=a.assistant.orbit.picture(item,12,512);
        a.click(photo,()->a.detail(item,photo));
        a.add(cell,photo,BOTH,132,0);
        String caption=label==review?a.s(locked?keep_item:copy_label):
            label==similar && locked?a.s(chosen_item):a.s(quality_value,item.analysis.detail);
        if(!locked) {
            CheckBox check=new CheckBox(a);
            check.setText(item.favorite?a.s(save_fav):caption);
            check.setTextColor(a.ink);
            check.setTextSize(13);
            check.setChecked(selected.contains(item));
            check.setOnCheckedChangeListener((box,on)->{
                if(on)selected.add(item);else selected.remove(item);
                update();
            });
            a.add(cell,check,BOTH,46,0);
        } else {
            TextView keep=a.text(caption,14,a.accent,false);
            keep.setGravity(Gravity.CENTER);
            a.add(cell,keep,BOTH,46,0);
        }
        a.add(parent,cell,0,WRAP,1);
    }
    private void update() {
        Button submit=dialog.getButton(-1);
        submit.setEnabled(!selected.isEmpty());
        submit.setText(a.s(fold_selected,selected.size()));
    }
    private void confirm() {
        new AlertDialog.Builder(a).setTitle(ask_confirm).setMessage(a.s(fold_message,selected.size()))
            .setNegativeButton(cancel,null).setPositiveButton(apply,(d,b)->{
                dialog.dismiss();
                if(!a.active || a.items!=snapshot || selected.stream().anyMatch(i->i.hidden)) {
                    a.toast(a.s(review_stale));return;
                }
                a.db.setHidden(new ArrayList<>(selected),true);
                a.toast(a.s(folded,selected.size()));
                a.render();
            }).show();
    }
}
