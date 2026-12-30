package studio.luma.album;

import android.content.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import studio.luma.album.Library.Item;
import static studio.luma.album.R.string.*;

final class Curator {
    static final class Group {
        String id,title;
        final List<Item> items=new ArrayList<>();
        Group(String id,String title){this.id=id;this.title=title;}
        void add(Item i){items.add(i);}
    }
    final List<Group> people=new ArrayList<>(),bursts=new ArrayList<>(),events=new ArrayList<>(),stories=new ArrayList<>();
    final Map<String,Group> persons=new LinkedHashMap<>(),byBurst=new HashMap<>(),byEvent=new HashMap<>();
    final Map<String,String> names=new HashMap<>();
    final List<Item> pool=new ArrayList<>();
    final List<Item> all;
    final Context app;
    final SharedPreferences prefs;
    static String identity(Item i){return i.hash==null?i.key:i.hash;}
    static int rank(Item i){return (i.favorite?20:0)+(i.analysis==null?40:i.analysis.score);}
    static LocalDate date(Item i){return LocalDate.parse(i.day.substring(0,10));}
    static boolean has(Item i,String id) {
        if(i.analysis!=null) for(Analysis.Portrait p:i.analysis.faces) if(p.person.equals(id)) return true;
        return false;
    }
    String search(Item item) {
        Group event=byEvent.get(item.key);
        return names.getOrDefault(item.key,"")+" "+(event==null?"":prefs.getString(event.id,""));
    }
    Curator(Context app,SharedPreferences prefs,List<Item> all) {
        this.app=app; this.prefs=prefs; this.all=all;
        Set<String> unique=new HashSet<>();
        Map<String,Group> months=new LinkedHashMap<>(),years=new LinkedHashMap<>();
        Group anniversary=new Group("anniversary",app.getString(last_year));
        LocalDate now=LocalDate.now();
        Group current=null;
        List<Group> recent=new ArrayList<>();
        for(Item i:all) {
            if(i.hidden) continue;
            if(i.analysis!=null) for(Analysis.Portrait p:i.analysis.faces) {
                Group person=persons.computeIfAbsent(p.person,id->new Group(id,prefs.getString("person:"+id,
                    app.getString(portrait_name,persons.size()+1))));
                if(person.items.isEmpty() || person.items.get(person.items.size()-1)!=i) person.add(i);
                names.merge(i.key,person.title,(a,b)->a+" "+b);
            }
            if(i.screenshot || !unique.add(identity(i))) continue;
            pool.add(i);
            LocalDate day=date(i);
            if(day.getYear()!=now.getYear() && MonthDay.from(now).equals(MonthDay.from(day))) anniversary.add(i);
            months.computeIfAbsent(i.month,k->new Group(k,app.getString(month_mix,k))).add(i);
            String year=i.day.substring(0,4);
            years.computeIfAbsent(year,k->new Group(k,app.getString(year_mix,k))).add(i);
            if(current==null || !date(current.items.get(0)).equals(day) ||
               current.items.get(current.items.size()-1).taken-i.taken>10800000L) {
                current=new Group("event:"+i.key,"");
                events.add(current);
            }
            current.add(i);
            if(i.video || i.analysis==null) continue;
            recent.removeIf(g->g.items.get(0).taken-i.taken>18000);
            Group group=null;
            for(Group g:recent) if(g.items.get(0).analysis.alike(i.analysis) &&
                g.items.get(g.items.size()-1).taken-i.taken<=8000) {group=g;break;}
            if(group==null) {
                group=new Group("burst:"+i.key,i.day);
                recent.add(group); bursts.add(group);
            }
            group.add(i);
        }
        people.addAll(persons.values());
        people.sort(Comparator.comparingInt((Group g)->g.items.size()).reversed());
        bursts.removeIf(g->g.items.size()<2);
        for(Group group:bursts) {
            String first=prefs.getString(group.id,"");
            group.items.sort(Comparator.comparingInt((Item i)->i.key.equals(first)?1000:rank(i)).reversed());
            for(Item i:group.items) byBurst.put(i.key,group);
        }
        events.removeIf(g->g.items.size()<2);
        for(Group g:events) {
            String day=date(g.items.get(0)).format(DateTimeFormatter.ofPattern(app.getString(event_date)));
            Map<String,Integer> votes=new LinkedHashMap<>();
            for(Item i:g.items) if(i.labels!=null) for(String tag:i.labels.split(" "))
                if(!tag.isEmpty()) votes.merge(tag,1,Integer::sum);
            String topic=votes.entrySet().stream().filter(e->e.getValue()>=2).max(Map.Entry.comparingByValue())
                .map(Map.Entry::getKey).orElse("");
            g.title=prefs.getString(g.id,topic.isEmpty()?app.getString(day_event,day):app.getString(story_event,day,topic));
            for(Item i:g.items) byEvent.put(i.key,g);
        }
        remember(anniversary);
        for(Group g:years.values()) remember(g);
        for(Group g:months.values()) remember(g);
        for(Group g:events) remember(g);
    }
    private void remember(Group group) {
        if(group.items.size()<2) return;
        Group memory=new Group(group.id,group.title);
        memory.items.addAll(highlights(group.items,16));
        if(memory.items.size()<2) return;
        for(Group s:stories) if(s.items.equals(memory.items)) return;
        stories.add(memory);
    }
    List<Item> highlights(List<Item> input,int max) {
        List<Item> ordered=new ArrayList<>(input);
        ordered.sort(Comparator.comparingInt((Item i)->rank(i)+(isPick(i)?35:0)).reversed());
        List<Item> picks=new ArrayList<>();
        Set<String> used=new HashSet<>();
        Set<Group> selected=new HashSet<>();
        for(Item i:ordered) {
            if(i.hidden || !used.add(identity(i))) continue;
            Group g=byBurst.get(i.key);
            if(g!=null && !selected.add(g)) continue;
            picks.add(i);
        }
        if(picks.size()>max) {
            List<Item> varied=new ArrayList<>();
            Set<String> days=new HashSet<>();
            for(Item i:picks) if(days.add(i.day.substring(0,10)) && varied.size()<max) varied.add(i);
            for(Item i:picks) if(varied.size()<max && !varied.contains(i)) varied.add(i);
            picks=varied;
        }
        picks.sort(Comparator.comparingLong(i->i.taken));
        return picks;
    }
    boolean isPick(Item i) {Group g=byBurst.get(i.key);return g!=null && g.items.get(0)==i;}
}
