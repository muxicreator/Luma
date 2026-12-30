package studio.luma.album;

import android.content.Context;
import java.time.*;
import java.util.*;
import java.util.regex.*;
import studio.luma.album.Library.Item;
import static studio.luma.album.R.string.*;

final class Request {
    final Context context;
    final Curator curator;
    final String raw;
    final List<Item> result=new ArrayList<>();
    final List<List<String>> terms=new ArrayList<>();
    final List<String> people=new ArrayList<>();
    int failure,action,limit=0,year,month,day,season;
    LocalDate from,to;
    boolean prior,shots,photos,videos,pick,burst,big,favorites,faces,many;
    String tag="";
    Request(Context context,Curator c,String prompt,List<Item> matches,boolean highlights) {
        this.context=context; curator=c; raw=prompt;
        action=op_show;pick=highlights;
        result.addAll(matches);
        if(result.isEmpty())failure=no_match;
    }
    Request(Context context,Curator c,String input,List<Item> last) {
        this.context=context; curator=c;
        raw=input.trim().toLowerCase(Locale.ROOT);
        if(has(cmd_ban)){failure=not_supported;return;}
        if(has(cmd_undo)){action=undo;return;}
        prior=has(cmd_scope) || (!last.isEmpty() && has(cmd_narrow));
        if(prior && last.isEmpty()){failure=no_context;return;}
        String text=raw;
        if(has(cmd_tag)) {
            Matcher match=pattern(cmd_quote).matcher(input);
            if(!match.find()){failure=pending_tag;return;}
            tag=match.group(1).trim().replaceAll("\\s+","_");
            if(tag.isEmpty() || tag.length()>40){failure=pending_tag;return;}
            text=text.replace(match.group().toLowerCase(Locale.ROOT),"");action=op_tag;
        } else if(has(cmd_hide))action=hide;
        else if(has(cmd_fav))action=star;
        else if(has(cmd_story))action=play_story;
        else action=op_show;

        for(Curator.Group g:c.people) {
            String name=g.title.toLowerCase(Locale.ROOT);
            if(text.contains(name)){people.add(g.id); text=text.replace(name," ");}
        }
        String filter=text;
        shots=test(filter,cmd_screen); videos=test(filter,cmd_movie);
        photos=test(filter,cmd_photo);
        many=test(filter,cmd_many); faces=many || test(filter,cmd_people);
        big=test(filter,cmd_size); favorites=action!=star && test(filter,cmd_saved);
        burst=test(filter,cmd_burst);pick=test(filter,cmd_pick);
        int count=number(cmd_count);
        if(count==0 && has(cmd_count)){failure=no_request;return;}
        limit=count;
        calendar();
        if(failure!=0)return;
        for(int rule:new int[]{cmd_narrow,cmd_quote,cmd_scope,cmd_hide,cmd_fav,cmd_tag,cmd_story,cmd_burst,cmd_pick,cmd_movie,
            cmd_photo,cmd_screen,cmd_size,cmd_saved,cmd_many,cmd_people,cmd_count,cmd_relative,cmd_when,cmd_y,cmd_m,cmd_d,
            cmd_noise,cmd_all,cmd_filler}) text=pattern(rule).matcher(text).replaceAll(" ");
        Map<String,List<String>> aliases=new HashMap<>();
        for(String row:context.getString(cmd_synonyms).split("[|]")) {
            String[] a=row.split(":"); aliases.put(a[0],Arrays.asList(a[1].split(",")));
        }
        for(String token:text.trim().split("\\s+")) if(!token.isEmpty())
            terms.add(aliases.getOrDefault(token,Collections.singletonList(token)));
        if(!prior && people.isEmpty() && terms.isEmpty() && !has(cmd_all) && !shots && !faces && !burst && !pick &&
            !videos && !has(cmd_when) && !has(cmd_relative) && year==0 && month==0 && day==0 && !big && !favorites) {
            failure=no_request;return;
        }
        for(Item i:prior?last:c.all) {
            if(i.hidden || (shots && !i.screenshot) || (!photos && videos && !i.video) ||
               (photos && !videos && i.video) || (favorites && !i.favorite))continue;
            if(faces && (i.analysis==null || i.analysis.faces.size()<(many?2:1)))continue;
            if(burst && !c.byBurst.containsKey(i.key)) continue;
            if(!matchesDate(Curator.date(i)))continue;
            if(!people.stream().allMatch(id->Curator.has(i,id)))continue;
            String corpus=(i.corpus()+" "+c.search(i)).toLowerCase(Locale.ROOT);
            if(!terms.stream().allMatch(group->group.stream().anyMatch(corpus::contains)))continue;
            result.add(i);
        }
        if(pick) {
            if(burst) result.removeIf(i->!c.isPick(i));
            else {
                List<Item> best=c.highlights(result,limit>0?limit:10);
                result.clear();result.addAll(best);
            }
            result.sort(Comparator.comparingInt(Curator::rank).reversed());
        } else if(big) result.sort(Comparator.comparingLong((Item i)->i.bytes).reversed());
        if(limit>0 && result.size()>limit)result.subList(limit,result.size()).clear();
        if(action==play_story) {
            if(!shots)result.removeIf(i->i.screenshot);
            List<Item> story=c.highlights(result,16);
            result.clear();result.addAll(story);
        }
        if(result.isEmpty())failure=no_match;
    }

    private Pattern pattern(int id){return Pattern.compile(context.getString(id));}
    private boolean test(String s,int id){return pattern(id).matcher(s).find();}
    private boolean has(int id){return test(raw,id);}
    private boolean hasCount(){return has(cmd_count);}
    private int number(int id) {
        Matcher matcher=pattern(id).matcher(raw);
        return matcher.find()?Integer.parseInt(matcher.group(1)):0;
    }
    private void calendar() {
        LocalDate now=LocalDate.now();
        year=number(cmd_y); month=number(cmd_m);day=number(cmd_d);
        if(month>12 || day>31 || (has(cmd_m) && month==0) || (has(cmd_d) && day==0)){failure=no_request;return;}
        if(has(cmd_today))from=to=now;
        if(has(cmd_yesterday))from=to=now.minusDays(1);
        if(has(cmd_before))from=to=now.minusDays(2);
        if(has(cmd_relative)){from=now.minusDays(Math.max(0,number(cmd_relative)-1));to=now;}
        if(has(cmd_thisyear))year=now.getYear();
        if(has(cmd_lastyear))year=now.getYear()-1;
        if(has(cmd_older))year=now.getYear()-2;
        if(has(cmd_thisperiod) || has(cmd_lastperiod)) {
            LocalDate d=has(cmd_lastperiod)?now.minusMonths(1):now;
            year=d.getYear();month=d.getMonthValue();
        }
        if(has(cmd_thisweek) || has(cmd_lastweek)){
            from=now.with(DayOfWeek.MONDAY).minusWeeks(has(cmd_lastweek)?1:0);to=from.plusDays(6);
        }
        int[] seasons={cmd_spring,cmd_summer,cmd_autumn,cmd_winter};
        for(int j=0;j<4;j++)if(has(seasons[j]))season=j+1;
    }
    private boolean matchesDate(LocalDate date){
        return (from==null || (!date.isBefore(from) && !date.isAfter(to))) &&
            (year==0 || date.getYear()==year) && (month==0 || date.getMonthValue()==month) &&
            (day==0 || date.getDayOfMonth()==day) && (season==0 || date.getMonthValue()%12/3==season%4);
    }
}
