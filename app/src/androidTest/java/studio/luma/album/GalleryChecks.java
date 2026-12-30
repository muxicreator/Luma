package studio.luma.album;

import android.app.*;
import android.content.*;
import android.os.Bundle;
import java.io.*;
import org.json.*;
import java.time.*;
import java.util.*;
import studio.luma.album.Library.Item;

public final class GalleryChecks extends Instrumentation {
    private int checks;
    private String fixture(String key) {
        Context c=getContext();
        return c.getString(c.getResources().getIdentifier(key,"string",c.getPackageName()));
    }
    private void expect(boolean ok,String message) {
        if(!ok)throw new AssertionError(message);
        checks++;
    }
    private Item item(String id,LocalDateTime date,String labels,int score,long signature) {
        Item i=new Item();
        i.key=i.name=id;i.folder="DCIM";
        i.taken=date.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        i.day=date.toLocalDate().toString();i.month=i.day.substring(0,7);
        i.labels=labels;i.analysis=new Analysis();
        i.analysis.score=score;i.analysis.signature=signature;
        return i;
    }
    private void checkUpdates() throws Exception {
        String hash="ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad";
        JSONObject json=new JSONObject().put("versionCode",4).put("versionName","0.4.0")
            .put("sha256",hash).put("size",3).put("notes","Test");
        UpdateFeed.Release update=UpdateFeed.parse(json.toString());
        expect(update.newerThan(3) && !update.newerThan(4) && !update.newerThan(5),"Only upgrade");
        expect(update.path().equals("/releases/Luma-0.4.0-release.apk"),"Same-origin APK path");
        ByteArrayOutputStream output=new ByteArrayOutputStream();
        UpdateFeed.copyVerified(new ByteArrayInputStream(new byte[]{97,98,99}),output,update,p->{});
        expect(output.size()==3,"Verified APK stream");
        for(String bad:new String[]{"ab","bad","abcd"}) {
            try {
                UpdateFeed.copyVerified(new ByteArrayInputStream(bad.getBytes("UTF-8")),output,update,p->{});
                throw new AssertionError("Accepted invalid bytes");
            } catch(SecurityException expected) {checks++;}
        }
        for(String key:new String[]{"versionCode","versionName","size","sha256"}) {
            JSONObject broken=new JSONObject(json.toString()).put(key,"../invalid");
            try {
                UpdateFeed.parse(broken.toString());
                throw new AssertionError("Accepted invalid "+key);
            } catch(JSONException | NumberFormatException expected) {checks++;}
        }
        try {
            UpdateFeed.verifyPackage(getTargetContext(),new File(getTargetContext().getPackageCodePath()),update);
            throw new AssertionError("Accepted existing package as an upgrade");
        } catch(SecurityException expected) {checks++;}
    }
    @Override public void onCreate(Bundle args) {super.onCreate(args);start();}
    @Override public void onStart() {
        Bundle report=new Bundle();
        Context context=getTargetContext();
        SharedPreferences prefs=context.getSharedPreferences("isolated-checks",Context.MODE_PRIVATE);
        prefs.edit().clear().commit();
        try {
            checkUpdates();
            LocalDateTime d=LocalDate.of(LocalDate.now().getYear()-1,7,18).atTime(12,0);
            Item hidden=item("hidden",d.plusSeconds(8),fixture("beach"),98,0);hidden.hidden=true;
            Item best=item("best",d.plusSeconds(2),fixture("beach"),93,0);
            Item blurred=item("blurred",d,fixture("beach"),21,1);
            Item clip=item("movie",d.minusMinutes(1),fixture("flowers"),67,0);clip.video=true;
            Item dog=item("dog",d.minusDays(8),fixture("dog"),80,-1);
            Item cat=item("cat",d.minusDays(8).minusMinutes(8),fixture("cat"),70,0);
            Item snap=item("screen",d.minusDays(9),"",10,2);snap.screenshot=true;
            List<Item> items=Arrays.asList(hidden,best,blurred,clip,dog,cat,snap);
            Curator c=new Curator(context,prefs,items);
            List<Item> none=Collections.emptyList();
            Item group=item("group",d.plusMonths(3),"",80,0);
            Item solo=item("solo",d.plusMonths(3),"",80,0);
            for(String name:new String[]{"p1","p2"}) {
                Analysis.Portrait p=new Analysis.Portrait(new float[128],0,0,1,0);
                p.person=name;
                group.analysis.faces.add(p);
                if(name.equals("p1"))solo.analysis.faces.add(p);
            }
            group.favorite=solo.favorite=true;
            Curator autumn=new Curator(context,prefs,Arrays.asList(solo,group,best));
            Request friends=new Request(context,autumn,fixture("friends"),none);
            expect(friends.result.equals(Collections.singletonList(group)),"Autumn group portraits");
            expect(new Request(context,autumn,fixture("refine"),friends.result).result.equals(friends.result),"Narrow within results");
            expect(c.bursts.size()==1 && c.isPick(best),"Burst winner");
            expect(c.events.size()==2,"Event boundaries");
            expect(c.stories.get(0).items.equals(Arrays.asList(cat,dog,clip,best)),"Chronological deduplication");
            expect(new Request(context,c,fixture("summer"),none).result.equals(Arrays.asList(best,blurred)),"Seasonal search");
            expect(new Request(context,c,context.getString(R.string.search_prompt),none).result.equals(Arrays.asList(best,blurred)),"Home search prompt");
            expect(context.getString(R.string.coast).equals(c.places.get(best.key)),"Coastal scene grouping");
            expect(new Request(context,c,fixture("date"),none).result.equals(Arrays.asList(best,blurred)),"Month and day");
            expect(new Request(context,c,context.getString(R.string.example2),none).result.equals(Collections.singletonList(clip)),"Movie filter");
            expect(new Request(context,c,context.getString(R.string.example3),none).result.equals(Collections.singletonList(best)),"Burst query");
            Request pets=new Request(context,c,context.getString(R.string.example1),none);
            expect(pets.result.equals(Arrays.asList(dog,cat)),"Pet results");
            Request follow=new Request(context,c,context.getString(R.string.example5),pets.result);
            expect(follow.result.equals(pets.result) && follow.action==R.string.star,"Follow-up scope");
            expect(new Request(context,c,context.getString(R.string.example6),pets.result).action==R.string.op_tag,"Tag preview");
            expect(new Request(context,c,fixture("deny"),pets.result).failure!=0,"Reject deletion");
            expect(new Request(context,c,fixture("out"),none).result.isEmpty(),"No match");
            expect(new Request(context,c,fixture("screens"),none).result.equals(Collections.singletonList(snap)),"Screen-only filter");
            prefs.edit().putString(c.bursts.get(0).id,blurred.key).commit();
            c=new Curator(context,prefs,items);
            expect(c.isPick(blurred) && c.stories.get(0).items.contains(blurred),"Manual override in playback");
            for(Item i:Arrays.asList(best,blurred,dog,cat))i.labels=fixture("trip");
            dog.taken=d.minusHours(15).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
            cat.taken=dog.taken-60000;
            c=new Curator(context,prefs,items);
            expect(c.events.size()==1 && c.events.get(0).theme.equals(fixture("trip")),"Travel grouping");
            List<Item> scale=new ArrayList<>();
            for(int n=0;n<2000;n++)scale.add(item("sample"+n,d.minusMinutes(35L*n),fixture("cat"),55,n));
            c=new Curator(context,prefs,scale);
            expect(c.stories.stream().allMatch(g->g.items.size()<=16),"Story bounds");
            expect(new Request(context,c,context.getString(R.string.example1),none).result.size()==2000,"Large query");
            report.putString("checks",Integer.toString(checks));
            finish(Activity.RESULT_OK,report);
        } catch(Throwable error) {
            report.putString("failure",android.util.Log.getStackTraceString(error));
            finish(Activity.RESULT_CANCELED,report);
        } finally {prefs.edit().clear().commit();}
    }
}
