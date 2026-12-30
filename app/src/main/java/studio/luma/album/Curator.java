package studio.luma.album;

import android.content.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.regex.Pattern;
import studio.luma.album.Library.Item;
import static studio.luma.album.R.string.*;

final class Curator {
    static final class Group {
        String id,title,theme="";
        final List<Item> items=new ArrayList<>();
        Group(String id,String title){this.id=id;this.title=title;}
        void add(Item i){items.add(i);}
    }
    final List<Group> people=new ArrayList<>(),bursts=new ArrayList<>(),events=new ArrayList<>(),stories=new ArrayList<>();
    final Map<String,Group> persons=new LinkedHashMap<>(),byBurst=new HashMap<>(),byEvent=new HashMap<>();
    final Map<String,String> names=new HashMap<>(),places=new HashMap<>();
    final Map<Integer,Pattern> themes=new LinkedHashMap<>();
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
        return places.getOrDefault(item.key,"")+" "+names.getOrDefault(item.key,"")+" "+(event==null?"":prefs.getString(event.id,"")+" "+event.theme);
    }
    private void rule(int title,int pattern){themes.put(title,Pattern.compile(app.getString(pattern)));}
    private void inferTheme(Group group) {
        int best=0,portraits=0;
        for(Item i:group.items)if(i.analysis!=null && i.analysis.faces.size()>1)portraits++;
        for(Map.Entry<Integer,Pattern> e:themes.entrySet()) {
            int hits=0;
            for(Item i:group.items) {
                String evidence=(i.labels==null?"":i.labels)+" "+i.note+" "+i.caption;
                if(e.getValue().matcher(evidence).find())hits++;
            }
            if(hits>=Math.max(2,(group.items.size()+3)/4) && hits>best) {
                best=hits;group.theme=app.getString(e.getKey());
            }
        }
        if(best==0 && portraits>=2)group.theme=app.getString(person_moment);
    }
    Curator(Context app,SharedPreferences prefs,List<Item> all) {
        this.app=app; this.prefs=prefs; this.all=all;
        rule(wedding_title,wedding_rule);rule(birthday_title,birthday_rule);
        rule(graduation_title,graduation_rule);rule(travel_title,travel_rule);
        rule(party_title,party_rule);rule(concert_title,concert_rule);
        rule(meal_title,meal_rule);rule(outdoor_title,outdoor_rule);
        Set<String> unique=new HashSet<>();
        Map<String,Group> months=new LinkedHashMap<>(),years=new LinkedHashMap<>();
        Group anniversary=new Group("anniversary",app.getString(last_year));
        LocalDate now=LocalDate.now();
        Group current=null;
        List<Group> recent=new ArrayList<>();
        Set<String> scenes=new HashSet<>(Arrays.asList(app.getString(place_names).split("[|]")));
        String beach=app.getString(beach_label),lake=app.getString(lake_label);
        for(Item i:all) {
            if(i.hidden) continue;
            String place=prefs.getString("place:"+i.key,"");
            if(place.isEmpty() && i.labels!=null) {
                for(String label:i.labels.split(" ")) if(scenes.contains(label)) {
                    place=label.equals(beach)?app.getString(coast):label.equals(lake)?app.getString(shore):label;
                    break;
                }
            }
            if(!place.isEmpty())places.put(i.key,place);
            if(i.analysis!=null) for(Analysis.Portrait p:i.analysis.faces) {
                Group person=persons.computeIfAbsent(p.person,id->new Group(id,prefs.getString("person:"+id,
                    app.getString(portrait_name,persons.size()+1))));
                if(person.items.isEmpty() || person.items.get(person.items.size()-1)!=i) person.add(i);
                names.merge(i.key,person.title,(a,b)->a+" "+b);
            }
            if(i.screenshot || !unique.add(identity(i))) continue;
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
        for(Group g:events)inferTheme(g);
        for(int j=events.size()-1;j>0;j--) {
            Group older=events.get(j), newer=events.get(j-1);
            Item last=newer.items.get(newer.items.size()-1);
            if(older.theme.equals(app.getString(travel_title)) && older.theme.equals(newer.theme)
                && last.taken-older.items.get(0).taken<=86400000L) {
                newer.items.addAll(older.items);events.remove(j);
            }
        }
        DateTimeFormatter fmt=DateTimeFormatter.ofPattern(app.getString(event_date));
        for(Group g:events) {
            String day=date(g.items.get(0)).format(fmt);
            String first=date(g.items.get(g.items.size()-1)).format(fmt);
            if(!first.equals(day)) day=app.getString(date_span,first,day);
            Map<String,Integer> votes=new LinkedHashMap<>();
            for(Item i:g.items) if(i.labels!=null) for(String tag:i.labels.split(" "))
                if(!tag.isEmpty()) votes.merge(tag,1,Integer::sum);
            String topic=votes.entrySet().stream().filter(e->e.getValue()>=2).max(Map.Entry.comparingByValue())
                .map(Map.Entry::getKey).orElse("");
            if(!g.theme.isEmpty())topic=g.theme;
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
        ordered.sort(Comparator.comparingInt((Item i)->isPick(i)?1000+rank(i):rank(i)).reversed());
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
            picks.sort(Comparator.comparingInt(Curator::rank).reversed());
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
