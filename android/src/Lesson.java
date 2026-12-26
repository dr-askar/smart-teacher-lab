package org.askar.teacherlab;
import java.util.*;
import org.json.*;

final class Lesson {
    static final String[] FREE={"z-ai/glm-5.3:free","prime-intellect/intellect-4:free",
        "nvidia/nemotron-3-ultra-550b-a55b:free","google/gemma-4-31b-it:free","google/gemma-4-26b-a4b-it:free"};
    static int choose(int[] scores,int avoid){
        int best=-1;
        for(int i=0;i<FREE.length;i++)
            if(i!=avoid&&(best<0||scores[i]>scores[best]))best=i;
        return best;
    }
    static String brief(String text,int level,boolean quiz){
        String s=text.toLowerCase(Locale.ROOT);
        String stage=new String[]{"Infer age from the request.","Primary school. Concrete objects and short instructions.",
            "Middle school. Connect observation to a rule.","High school. Quantify and test assumptions.",
            "University. Include a boundary case and model limitations."}[level];
        String topic=s.matches("(?s).*(أوم|قانون اوم|ohm|مقاوم[ةا]|كهربا).*")?
            "Circuit: distinguish voltage, resistance and current. For an ideal resistor use I=V/R, R>0. Test 12V/6Ω=2A and zero voltage. Distinguish electron drift and conventional current.":
            s.matches("(?s).*(كيمياء|حمض|قلوي|هيدروجيني|\\bph\\b).*")?
            "Chemistry: conserve matter. State assumptions, never average pH values linearly.":
            s.matches("(?s).*(كسر|كسور|مثلث|رياضيات|دالة|هندس).*")?
            "Math: connect symbols to a visual proof. Check the domain and a counterexample.":
            s.matches("(?s).*(لغ[ةت]|نحو|إعراب|صرف|إملاء).*")?
            "Language: use sentences in context, contrast a common mistake with the correct form and explain the rule.":
            s.matches("(?s).*(منطق|بواب).*")?
            "Logic: check each output against the truth table. Include a case distinguishing OR from XOR when relevant.":
            "Use the discipline's own evidence and terminology. Distinguish cause from correlation.";
        return "\nAudience: "+stage+" "+topic+" Follow explicit constraints in the lesson. Arabic unless requested otherwise. "+
            (quiz?"Test transfer with plausible misconceptions. Independently solve each item before setting its answer.":
            "Make the first screen a working scene. Let learners predict, manipulate, then explain. Derive every reading, visual and feedback from the same state. Test initial, changed, extreme and reset states before returning code. No dead controls or placeholder text.");
    }
    static final String GAME="Write five progressively harder application questions about the requested lesson. Return ONLY a JSON array, no code or markdown. Each object has exactly these fields: q (unique question string), choices (three different strings), correct (zero-based integer 0,1,2), why (short explanation of why the correct choice works). One unambiguous answer each. Vary correct positions. Do not reference option numbers or letters. Plain text only.";
    static String game(String raw,String template)throws Accounts.Notice{
        try{
            JSONArray a=new JSONArray(raw.substring(raw.indexOf('['),raw.lastIndexOf(']')+1));
            if(a.length()!=5)throw new JSONException("count");
            Set<String> seen=new HashSet<>();
            JSONArray clean=new JSONArray();
            for(int i=0;i<a.length();i++){
                JSONObject o=a.getJSONObject(i);
                String q=o.getString("q").trim(),why=o.getString("why").trim();
                JSONArray c=o.getJSONArray("choices");
                if(!seen.add(q)||q.isEmpty()||why.isEmpty()||c.length()!=3||!o.get("correct").toString().matches("[012]"))throw new JSONException("invalid");
                Set<String> distinct=new HashSet<>();
                for(int j=0;j<3;j++){
                    String val=c.getString(j).trim();
                    if(val.isEmpty()||!distinct.add(val))throw new JSONException("option");
                }
                clean.put(new JSONObject().put("q",q).put("why",why).put("choices",c).put("correct",o.getInt("correct")));
            }
            return template.replace("__DATA__",clean.toString().replace("<","\\u003c").replace(">","\\u003e"));
        }catch(Exception e){throw new Accounts.Notice("لم تصل خمسة تحديات مكتملة بخيارات مختلفة. لم تُعرض لعبة ناقصة.");}
    }
    static void validate(String html)throws Accounts.Notice{
        String h=html.toLowerCase(Locale.ROOT);
        if(h.split("<script\\b",-1).length!=h.split("</script>",-1).length||
           !h.matches("(?s).*\\b(addeventlistener|onclick|oninput|onchange|onpointerdown|ontouchstart|onmousedown|onkeydown)\\b.*"))
            throw new Accounts.Notice("الكود ناقص أو لم أجد فيه تفاعلاً مع الطالب.");
    }
}
