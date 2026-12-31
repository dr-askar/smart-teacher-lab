package org.askar.teacherlab;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.widget.*;
import android.webkit.*;
import android.security.keystore.*;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;
import java.io.*;
import java.util.*;
import java.security.KeyStore;
import org.json.JSONObject;
import static java.nio.charset.StandardCharsets.UTF_8;

public class Lab extends Activity {
    static final int BLUE=0xff124c85, INK=0xff132843, GREEN=0xff06766b, BG=0xffeff5f8;
    static final String CHAT="ChatGPT", ROUTER="OpenRouter";
    static final String SHARED="Gemini المشترك";
    static final String SITE="https://smart-teacher-lab.dr-m-askar.workers.dev/";
    SharedPreferences prefs;
    final Studio history=new Studio();
    Accounts api=new Accounts();
    TextView badge,status,clock;
    EditText prompt;
    Spinner stage,mode;
    CheckBox game;
    int pendingRating=-1;
    int pickModel(){
        int[] scores=new int[Lesson.FREE.length];
        for(int i=0;i<scores.length;i++)scores[i]=prefs.getInt("rank."+Lesson.FREE[i],0);
        return Lesson.choose(scores,prefs.getInt("avoid",-1));
    }
    void rank(int pick,int delta){
        String key="rank."+Lesson.FREE[pick];
        int value=Math.max(-4,Math.min(4,prefs.getInt(key,0)+delta));
        prefs.edit().putInt(key,value).putInt("avoid",delta<0?pick:-1).apply();
    }
    Button generate,accounts;
    LinearLayout root;
    String provider,document,title,exported,design;
    volatile Accounts.Flow flow;
    volatile boolean dead;
    volatile boolean working;
    volatile Thread active;
    long started;
    boolean generating;
    final Handler handler=new Handler(Looper.getMainLooper());
    int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    GradientDrawable bg(int color,int radius){
        GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;
    }
    void add(LinearLayout parent,View v){
        LinearLayout.LayoutParams p=parent.getOrientation()==LinearLayout.HORIZONTAL?
            new LinearLayout.LayoutParams(0,-2,1):new LinearLayout.LayoutParams(-1,-2);
        p.setMargins(dp(3),dp(4),dp(3),dp(4));parent.addView(v,p);
    }
    LinearLayout row(){
        LinearLayout r=new LinearLayout(this);r.setGravity(Gravity.CENTER);add(root,r);return r;
    }
    TextView label(String t,int size,int color){
        TextView v=new TextView(this);v.setText(t);v.setTextSize(size);v.setTextColor(color);
        v.setGravity(Gravity.START);v.setPadding(dp(4),dp(3),dp(4),dp(3));add(root,v);return v;
    }
    Button button(LinearLayout p,String text,int color,Runnable fn){
        Button b=new Button(this);b.setAllCaps(false);b.setText(text);b.setTextSize(15);
        b.setBackground(bg(color,13));b.setTextColor(color==Color.WHITE?INK:Color.WHITE);
        b.setPadding(dp(5),dp(9),dp(5),dp(9));b.setMinHeight(dp(50));b.setOnClickListener(v->fn.run());add(p,b);return b;
    }
    void notice(String t){status.setText(t);}
    void toast(String t){Toast.makeText(this,t,Toast.LENGTH_LONG).show();}
    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        prefs=getSharedPreferences("private",MODE_PRIVATE);
        provider=prefs.getString("active",ROUTER);
        if(!prefs.contains("host"))prefs.edit().putString("host","urn:uuid:"+UUID.randomUUID()).commit();
        ScrollView scroll=new ScrollView(this);scroll.setFitsSystemWindows(true);scroll.setBackgroundColor(BG);
        scroll.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(14),dp(18),dp(14),dp(18));scroll.addView(root);setContentView(scroll);
        TextView hero=label("مختبر المعلم الذكي   /   ١٫١",23,Color.WHITE);
        hero.setTypeface(Typeface.DEFAULT_BOLD);
        GradientDrawable gradient=new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,new int[]{GREEN,0xff102b49});
        gradient.setCornerRadius(dp(22));hero.setBackground(gradient);hero.setPadding(dp(18),dp(22),dp(18),dp(22));
        label("ماذا تريد أن يجرّب طلابك؟",18,INK).setTypeface(Typeface.DEFAULT_BOLD);
        prompt=new EditText(this);prompt.setMinLines(3);prompt.setMaxLines(7);
        prompt.setGravity(Gravity.TOP|Gravity.START);prompt.setBackground(bg(Color.WHITE,14));
        prompt.setPadding(dp(14),dp(12),dp(14),dp(12));prompt.setTextSize(16);prompt.setTextColor(INK);
        prompt.setHint("جرّب دورة الماء أو دارة بجهد ٢٠ فولت ومقاومة ٤ أوم");
        prompt.setText(prefs.getString("draft",""));add(root,prompt);
        button(root,"شغّل من الوصف الآن • على جهازك",GREEN,this::instant);
        LinearLayout quick=row();
        button(quick,"دفتر القياسات",Color.WHITE,this::journal);
        button(quick,"اختر مشهداً",Color.WHITE,()->{
            if(working)return;
            try{
                org.json.JSONArray scenes=new org.json.JSONArray(asset("scenes.json"));
                String[] names=new String[scenes.length()];
                for(int i=0;i<names.length;i++)names[i]=scenes.getJSONObject(i).getString("title");
                new AlertDialog.Builder(this).setTitle("اختر تجربة البداية").setItems(names,(dialog,i)->{
                    try{
                        document=Scene.render(asset("atlas.txt"),Scene.parse(scenes.getJSONObject(i).toString()));
                        history.clear();pendingRating=-1;title=names[i];
                        notice("يُحفظ مشهد البداية. لتغيير القيم المحفوظة اختر تعديل.");preview();
                    }catch(Exception e){toast(describe(e));}
                }).show();
            }catch(Exception e){toast(describe(e));}
        });
        label("دورة الماء  ·  عدسات  ·  انكسار  ·  دارات  ·  مقذوفات  ·  بندول  ·  موجات",14,GREEN).setGravity(Gravity.CENTER);
        status=label("اكتب موضوعاً أو اختر مشهداً. التوليد عبر الإنترنت متاح بالأسفل.",15,INK);
        clock=label("",13,0xff536881);
        label("التوليد عبر الإنترنت",18,INK).setTypeface(Typeface.DEFAULT_BOLD);
        mode=new Spinner(this);
        mode.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,new String[]{"نشاط لأي درس • ٣ مواقف تفاعلية","توليد ذكي للمشاهد الستة • JSON","توليد HTML حر لأي موضوع"}));
        mode.setMinimumHeight(dp(50));add(root,mode);
        badge=label("",15,GREEN);
        LinearLayout accountRow=row();accounts=button(accountRow,"حسابات التوليد",Color.WHITE,this::choose);
        button(accountRow,"اختبار دارة حقيقية",Color.WHITE,this::probe);
        stage=new Spinner(this);
        stage.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,
            new String[]{"المرحلة حسب الوصف","ابتدائي","إعدادي","ثانوي","جامعي"}));
        stage.setSelection(prefs.getInt("grade",0));stage.setMinimumHeight(dp(48));add(root,stage);
        game=new CheckBox(this);game.setText("لعبة من ٥ أسئلة مع تصحيح وتفسير");game.setTextColor(INK);add(root,game);
        generate=button(root,"إنشاء التجربة",BLUE,this::create);
        button(root,"إنشاء عبر حصة الموقع بلا حساب",GREEN,this::guest);
        button(root,"المختبر الأصلي • ٦ تجارب إضافية",Color.WHITE,()->{
            try{
                String idea=JSONObject.quote(prompt.getText().toString().trim()).replace("<","\\u003c");
                document=Studio.page(asset("local.txt").replace("__IDEA__",idea));
                history.clear();pendingRating=-1;title="مختبر محلي";notice("تجربة محلية دون اتصال. لم تُرسل بيانات.");preview();
            }catch(Exception e){toast("تعذر فتح التجارب المحلية.");}
        });
        button(root,"نسخ طلب أو لصق نتيجة  •  JSON / HTML",Color.WHITE,()->{
            if(working)return;
            boolean guided=mode.getSelectedItemPosition()==0,structured=mode.getSelectedItemPosition()==1;
            EditText input=new EditText(this);input.setHint("الصق النتيجة هنا");input.setMaxLines(6);
            AlertDialog manual=new AlertDialog.Builder(this).setTitle(guided?"نشاط من JSON":structured?"مشهد من JSON":"تجربة HTML حرة")
                .setMessage("انسخ الطلب وأرسله بنفسك إلى محادثتك، ثم الصق الرد هنا. لا تنسخ بيانات شخصية. استخدم كوداً تثق به.")
                .setView(input).setNeutralButton("نسخ الطلب",null).setPositiveButton("معاينة",null).setNegativeButton("إغلاق",null).show();
            manual.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v->{
                try{
                    String task=(guided?asset("activity.txt"):structured?asset("rules.txt"):design)+"\n"+stage.getSelectedItem()+"\n"+prompt.getText();
                    ((android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("TeacherLab",task));
                    toast("تم نسخ الطلب فقط");
                }catch(Exception e){toast("تعذّر النسخ");}
            });
            manual.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
                try{
                    String result=input.getText().toString();
                    JSONObject data=structured?Scene.parse(result):null;
                    String page=guided?Instant.page(asset("inquiry.txt"),result):structured?Scene.render(asset("atlas.txt"),data):wrap(result);
                    title=structured?data.getString("title"):"تجربة مستوردة";document=page;history.clear();pendingRating=-1;
                    manual.dismiss();notice("استيراد محلي. لم يُرسل طلب.");preview();
                }catch(Exception e){toast(describe(e));}
            });
        });

        LinearLayout r=row();button(r,"تجاربي",GREEN,this::library);button(r,"عرض آخر تجربة",Color.WHITE,()->{
            if(document!=null)preview();else if(prefs.contains("last"))load(prefs.getString("last",""));else toast("لم تحفظ تجربة بعد");
        });
        button(root,"أفكار دروس قابلة للتعديل",Color.WHITE,()->{
            String[] names={"انكسار الضوء","تحدّي الدارات","رحلة قطرة ماء","سوق الكسور","محكمة النحو"};
            String[] ideas={
                "محاكاة لانكسار الضوء من الماء إلى الهواء. ارسم الشعاع والعمود وزاويتي السقوط والانكسار. اسمح بسحب الشعاع وأظهر الزاوية الحرجة والانعكاس الكلي عند تجاوزها وفق قانون سنيل.",
                "لعبة مهندس الدارات. في كل مرحلة يختار الطالب مقاومات على التوالي أو التوازي للوصول إلى تيار مستهدف. اعرض مخطط الدارة وفسّر أخطاء الحساب.",
                "مشهد لوادٍ وبحر وسحب. يتنبأ الطالب بأثر الحرارة والرياح على التبخر والتكاثف والهطول ثم يقارن حالتين. وضح تبسيطات النموذج.",
                "لعبة سوق الكسور. حضّر طلبات الزبائن بتقسيم أرغفة متساوية إلى أجزاء وسحبها إلى الميزان. اقبل الكسور المتكافئة وفسّرها بصرياً.",
                "محكمة نحوية. اختر علامة الإعراب للشاهد في كل جملة ثم اكشف الدليل من السياق، وانتقل من المفرد إلى المثنى والجمع."};
            new AlertDialog.Builder(this).setTitle("اختر فكرة ثم عدّل الوصف").setItems(names,(d,i)->{prompt.setText(ideas[i]);game.setChecked(false);prompt.requestFocus();}).show();
        });
        label("جرّب الآن دون اتصال",16,INK);
        r=row();button(r,"قانون أوم",Color.WHITE,()->example("ohm","قانون أوم"));
        button(r,"مقياس pH",Color.WHITE,()->example("ph","مقياس pH"));
        button(r,"المنطق",Color.WHITE,()->example("logic","البوابات المنطقية"));

        button(root,"مختبر القطع المكافئ  •  تحدّي إصابة الهدف",Color.WHITE,()->example("curve","مختبر القطع المكافئ"));
        button(root,"فتح الموقع  •  حصة الضيوف المشتركة",Color.WHITE,()->open(SITE));
        label("تصميم المهندس مؤيد ظفر الله عسكر\nصدقة جارية لروح المرحوم الأستاذ المربي ظفر الله محمد عسكر",13,0xff536881).setGravity(Gravity.CENTER);
        try{design=asset("prompt.txt");}catch(Exception e){design="Create a self-contained Arabic interactive HTML teaching simulation.";}
        tick.run();
        if(b==null)receive(getIntent());
    }
    @Override protected void onNewIntent(Intent request){
        super.onNewIntent(request);
        receive(request);
    }
    void receive(Intent request){
        if(!Intent.ACTION_SEND.equals(request.getAction()))return;
        CharSequence value=request.getCharSequenceExtra(Intent.EXTRA_TEXT);
        if(value==null||value.length()>120000||!value.toString().contains("<")){
            toast("شارك نص كود HTML كاملاً بدلاً من رابط المحادثة.");return;
        }
        String source=value.toString();
        new AlertDialog.Builder(this).setTitle("معاينة الكود المشارَك؟")
            .setMessage("شغّل فقط كوداً من مصدر تثق به. ستفتح التجربة محلياً دون اتصال بالشبكة.")
            .setNegativeButton("إلغاء",null).setPositiveButton("معاينة",(d,i)->{
                try{document=wrap(source);history.clear();title="تجربة مشارَكة";preview();}
                catch(Exception e){toast("لم يصل كود كامل. انسخ HTML والصقه يدوياً.");}
            }).show();
    }
    String asset(String file)throws Exception{return Accounts.read(getAssets().open(file));}
    void example(String file,String name){try{document=asset(file+".html");history.clear();title=name;notice("مثال محلي جاهز • "+name);preview();}catch(Exception e){toast("تعذر فتح المثال");}}
    void open(String url){
        try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE));}
        catch(Exception e){toast("تعذّر فتح المتصفح");}
    }
    @Override protected void onPause(){prefs.edit().putString("draft",prompt.getText().toString()).apply();super.onPause();}
    @Override protected void onDestroy(){
        dead=true;handler.removeCallbacksAndMessages(null);cancel();super.onDestroy();
    }
    void cancel(){try{if(flow!=null)flow.close();}catch(Exception ignored){}}
    void stopGeneration(){
        if(!working||!generating)return;
        Thread old=active;active=null;working=false;generating=false;
        if(old!=null)old.interrupt();
        api.abort();getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        notice("توقف انتظار النتيجة. يمكنك إعادة المحاولة. قد يكون المزوّد احتسب الطلب.");
    }
    final Runnable tick=new Runnable(){public void run(){
        if(dead)return;
        long sec=(SystemClock.elapsedRealtime()-started)/1000;
        if(generating&&sec>=140)stopGeneration();
        mode.setEnabled(!working);game.setEnabled(!working);
        boolean linked=SHARED.equals(provider)||prefs.contains(provider);
        badge.setText(SHARED.equals(provider)?"Gemini المشترك • استخدم حصة الموقع إن لم يتوفر":linked?(automatic()?"تلقائي  •  ":"حسابي  •  ")+provider:"تجارب جاهزة  •  اختر حسابك للتوليد");
        generate.setText(generating?"إيقاف الانتظار • "+sec+" ث":working?"جارٍ تنفيذ الطلب…":linked?"إنشاء عبر "+provider:"ربط حساب للتوليد");
        generate.setEnabled(!working||generating);generate.setAlpha(generate.isEnabled()?1f:.58f);
        accounts.setText(flow!=null?"إلغاء انتظار تسجيل الدخول":"حساباتي");
        clock.setText(working?"بانتظار الرد…":"يمكنك المحاولة فوراً");
        handler.postDelayed(this,500);
    }};
    interface Task {void run()throws Exception;}
    static String describe(Exception e){
        if(e instanceof Accounts.Notice)return e.getMessage();
        if(e instanceof java.net.SocketTimeoutException)return "انتهت مهلة الاتصال. أعد المحاولة أو غيّر الخدمة.";
        if(e instanceof java.net.UnknownHostException)return "تعذّر الوصول إلى عنوان الخدمة. تحقق من الإنترنت.";
        if(e instanceof org.json.JSONException)return "ردّ المزوّد بصيغة غير متوقعة. جرّب نموذجاً آخر.";
        if(e instanceof java.security.GeneralSecurityException)return "تعذّر فتح بيانات الحساب على الهاتف. أعد ربطه.";
        if(e instanceof IOException)return "انقطع الاتصال أو وصل رد غير مكتمل. أعد المحاولة.";
        return "تعذّرت معالجة النتيجة. جرّب وصفاً أقصر أو خدمة أخرى.";
    }
    void job(String message,Task task){job(message,task,false);}
    void job(String message,Task task,boolean generation){
        if(working)return;
        started=SystemClock.elapsedRealtime();generating=generation;
        working=true;notice(message);
        if(generation)getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        active=new Thread(()->{
            Thread self=Thread.currentThread();
            try{task.run();}
            catch(Exception e){ui(()->notice(describe(e)));}
            finally{handler.post(()->{if(active==self){flow=null;working=false;generating=false;active=null;getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);}});}
        });
        active.start();
    }
    void ui(Runnable fn){
        Thread owner=Thread.currentThread();
        runOnUiThread(()->{if(!dead&&(owner==active||owner==getMainLooper().getThread()))fn.run();});
    }
    SecretKey secret()throws Exception{
        KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);
        if(ks.containsAlias("lab"))return (SecretKey)ks.getKey("lab",null);
        KeyGenerator g=KeyGenerator.getInstance("AES","AndroidKeyStore");
        g.init(new KeyGenParameterSpec.Builder("lab",KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes("GCM").setEncryptionPaddings("NoPadding").build());
        return g.generateKey();
    }
    void saveToken(String id,JSONObject t)throws Exception{
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.ENCRYPT_MODE,secret());c.updateAAD(id.getBytes(UTF_8));
        String record=Accounts.b64(c.getIV())+"."+Accounts.b64(c.doFinal(t.toString().getBytes(UTF_8)));
        Accounts.require(prefs.edit().putString(id,record).commit());
    }
    JSONObject token(String id)throws Exception{
        String[] parts=prefs.getString(id,"").split("\\.");
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.DECRYPT_MODE,secret(),new GCMParameterSpec(128,Accounts.decode(parts[0])));
        c.updateAAD(id.getBytes(UTF_8));return new JSONObject(new String(c.doFinal(Accounts.decode(parts[1])),UTF_8));
    }
    static final String[] IDS={ROUTER,Accounts.GROQ,Accounts.CF,CHAT,Accounts.GEM,SHARED};
    static final String GROQ_KEYS="https://console.groq.com/keys",CF_KEYS="https://dash.cloudflare.com/profile/api-tokens";
    boolean automatic(){return prefs.getBoolean("auto",false);}
    List<String> linked(){
        List<String> names=new ArrayList<>();
        for(String id:IDS)if(prefs.contains(id))names.add(id);
        return names;
    }
    void select(String id){provider=id;prefs.edit().putString("active",id).apply();}
    void choose(){
        if(flow!=null){cancel();return;}
        if(working){toast("انتظر اكتمال الطلب");return;}
        String[] labels=new String[IDS.length+1];
        labels[0]=automatic()?"✓  اختيار تلقائي  •  إيقاف":"تفعيل الاختيار التلقائي";
        for(int i=0;i<IDS.length;i++){
            String id=IDS[i];
            if(SHARED.equals(id)){labels[i+1]=id+" • حسب التوفر";continue;}
            labels[i+1]=id+(prefs.contains(id)?(provider.equals(id)?"  •  مستخدم الآن":"  •  مرتبط"):
                i==0?"  •  دخول عبر Google":i==3?"  •  ربط تجريبي":i==4?"  •  Flash 3.8 بمفتاحك":i==1?"  •  مفتاح شخصي":"  •  رمز ومعرّف");
        }
        new AlertDialog.Builder(this).setTitle("حساباتي").setItems(labels,(d,i)->{
            if(i!=0){manage(IDS[i-1]);return;}
            if(automatic()){prefs.edit().putBoolean("auto",false).apply();notice("تم إيقاف التبديل التلقائي.");return;}
            if(linked().size()<2){toast("اربط خدمتين على الأقل للتبديل بينهما.");return;}
            new AlertDialog.Builder(this).setTitle("التبديل عند الفشل")
                .setMessage("يبدأ التطبيق بالحساب المحدد ويستمر معه عند النجاح. إذا فشلت المحاولة يختار الحساب التالي من حساباتك المرتبطة. لن يرسل الوصف إلا عند ضغطك مجدداً. تسري حدود وخطة كل حساب، بما فيها حصة ChatGPT إن ربطته.")
                .setPositiveButton("تفعيل",(x,y)->{prefs.edit().putBoolean("auto",true).apply();notice("تم التفعيل. يظهر اسم الخدمة على زر الإنشاء.");})
                .setNegativeButton("إلغاء",null).show();
        }).show();
    }
    void manage(String id){
        if(SHARED.equals(id)){
            prefs.edit().putBoolean("auto",false).apply();select(id);
            notice("المشترك يرسل الطلب عبر خادم المختبر إلى Gemini. لا تُدخل بيانات شخصية.");return;
        }
        boolean chat=id.equals(CHAT),linked=prefs.contains(id),direct=id.equals(Accounts.GEM)||id.equals(Accounts.GROQ)||id.equals(Accounts.CF);
        if(direct&&!linked){setup(id);return;}
        AlertDialog.Builder a=new AlertDialog.Builder(this).setTitle(id);
        if(!linked){
            a.setMessage(chat?"ربط تجريبي عبر متصفح الهاتف. بعد موافقتك تستهلك التجارب من حصة اشتراكك المؤهّل. ارجع إلى التطبيق بعد الموافقة.":"اختر Google أو حسابك في OpenRouter. يستخدم التطبيق النماذج المجانية فقط. ارجع إلى التطبيق بعد الموافقة.");
            a.setPositiveButton(chat?"متابعة مع ChatGPT":"متابعة مع OpenRouter",(d,i)->login(id,false));
            a.setNegativeButton("إلغاء",null);
        }else{
            a.setItems(new String[]{"استخدام هذا الحساب فقط",direct?"تحديث بيانات الربط":chat?"تجديد التفويض":"إدارة التفويض في OpenRouter",
                direct?"فحص الاتصال":chat?"إدارة استخدام ChatGPT":"فتح OpenRouter","فصل الحساب"},(d,i)->{
                if(i==0){prefs.edit().putBoolean("auto",false).apply();select(id);notice("سيتم إرسال وصف التجربة إلى "+id);}
                if(i==1){if(direct)setup(id);else if(chat)login(id,true);else open("https://openrouter.ai/keys");}
                if(i==2){
                    if(direct)job("جارٍ الفحص…",()->{api.check(token(id));ui(()->notice(verified(id)));});
                    else open(chat?"https://chatgpt.com/#settings/Usage":"https://openrouter.ai/");
                }
                if(i==3)job("جارٍ الفصل…",()->{
                    boolean revoked=false;
                    try{if(chat){api.revoke(token(id));revoked=true;}}catch(Exception ignored){}
                    prefs.edit().remove(id).commit();
                    String msg=revoked?"تم فصل الحساب.":"تم الفصل محلياً. ألغِ التفويض أيضاً من إعدادات "+id;
                    ui(()->{
                        if(id.equals(provider))select(linked().isEmpty()?SHARED:Accounts.next(id,linked()));
                        if(linked().size()<2)prefs.edit().putBoolean("auto",false).apply();
                        notice(msg);
                    });
                });
            });
        }
        a.show();
    }
    String verified(String id){
        if(Accounts.GEM.equals(id))return "تعرّف Google على المفتاح والنموذج. تتأكد الحصة عند أول توليد.";
        return id.equals(Accounts.CF)?"رمز Cloudflare نشط. يتأكد المعرّف وصلاحية التوليد عند أول طلب.":"تم التحقق من مفتاح Groq ووجود النموذج. لم تُرسل تجربة.";
    }
    EditText field(LinearLayout box,String hint,boolean secret){
        EditText e=new EditText(this);e.setSingleLine(true);e.setHint(hint);e.setTextDirection(View.TEXT_DIRECTION_LTR);
        e.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        e.setSaveEnabled(false);
        e.setInputType(android.text.InputType.TYPE_CLASS_TEXT|(secret?android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD:android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS));
        e.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        add(box,e);return e;
    }
    void setup(String id){
        boolean cf=id.equals(Accounts.CF),gem=id.equals(Accounts.GEM);
        ScrollView scroll=new ScrollView(this);
        LinearLayout box=new LinearLayout(this);box.setOrientation(LinearLayout.VERTICAL);box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        box.setPadding(dp(18),0,dp(18),dp(10));scroll.addView(box);
        TextView help=new TextView(this);help.setTextColor(INK);help.setTextSize(15);
        help.setText(gem?"أنشئ مفتاحاً لمشروع مجاني في Google AI Studio. اختر مشروعاً بلا فوترة. يُرسل الوصف والتعديلات إلى Google، فتجنّب بيانات الطلاب.":cf?"من لوحة Cloudflare انسخ Account ID ثم أنشئ User API Token مخصصاً لحسابك بصلاحيات Workers AI فقط (Read وEdit). لا تستخدم Global API Key.":"أنشئ مفتاحاً شخصياً في GroqCloud. اختر GPT-OSS أو Muse إذا كان متاحاً في خطتك المجانية.");
        add(box,help);
        if(gem)button(box,"فتح Google AI Studio",BLUE,()->open("https://aistudio.google.com/apikey"));
        else button(box,cf?"فتح صفحة الرموز":"إنشاء مفتاح Groq",BLUE,()->open(cf?CF_KEYS:GROQ_KEYS));
        if(cf)button(box,"لوحة الحساب",GREEN,()->open("https://dash.cloudflare.com/"));
        EditText accountId=cf?field(box,"Account ID",false):null;
        EditText key=field(box,gem?"Gemini API Key":cf?"User API Token":"Groq API Key",true);
        Spinner models=new Spinner(this);
        if(!cf&&!gem){
            models.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,new String[]{"GPT-OSS 120B","Muse Spark Open"}));
            add(box,models);
        }
        CheckBox free=new CheckBox(this);
        free.setText("أستخدم خطة مجانية. التطبيق لا يتحقق من الفوترة وقد يحاسبني المزوّد إذا فعّلت الدفع.");
        add(box,free);
        TextView note=new TextView(this);note.setText("يُحفظ الرمز مشفراً على الهاتف ويُرسل إلى المزوّد فقط.");add(box,note);
        AlertDialog a=new AlertDialog.Builder(this).setTitle("ربط "+id).setView(scroll).setPositiveButton("فحص وحفظ",null).setNegativeButton("إلغاء",null).create();
        a.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        a.show();
        a.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            if(!free.isChecked()){toast("تأكد من الخطة المجانية أولاً.");return;}
            String secret=key.getText().toString().trim(),account=cf?accountId.getText().toString().trim():"";
            String model=gem?Accounts.FLASH:models.getSelectedItemPosition()==1?Accounts.MUSE:Accounts.GPT;
            if(secret.isEmpty()||(cf&&!account.matches("[a-fA-F0-9]{32}"))){toast("راجع بيانات الربط");return;}
            key.setText("");a.dismiss();
            job("جارٍ فحص "+id+"…",()->{
                JSONObject t=new JSONObject().put("service",id).put("account",account).put("secret",secret).put("model",model);
                api.check(t);saveToken(id,t);
                ui(()->{select(id);notice(verified(id));});
            });
        });
    }
    void login(String id,boolean renew){
        job("أكمل الموافقة بالمتصفح ثم ارجع إلى المختبر.",()->{
            try(Accounts.Flow f=new Accounts.Flow(id.equals(CHAT),prefs.getString("host",""),renew?token(id):null)){
                flow=f;if(dead)return;ui(()->open(f.link));
                JSONObject t=api.exchange(f,f.waitCode());
                saveToken(id,t);
                ui(()->{select(id);notice("تم ربط "+id+". تستهلك التجارب من حصة هذا الحساب.");});
            }
        });
    }
    void journal(){
        if(working)return;
        try{
            String name=prompt.getText().toString().trim();if(name.isEmpty())name="دفتر القياسات";
            name=name.substring(0,Math.min(100,name.length()));
            String json=new JSONObject().put("title",name).toString().replace("<","\\u003c");
            document=Studio.page(asset("inquiry.txt").replace("__DATA__",json));
            title=name;history.clear();pendingRating=-1;notice("دفتر محلي لإدخال قياساتك.");preview();
        }catch(Exception e){toast(describe(e));}
    }
    void instant(){
        if(working)return;
        String idea=prompt.getText().toString().trim();
        try{
            if(Instant.clean(idea).matches("(?s).*(دور[ةه] (?:ال)?م(?:اء|ياه)|التبخر|التكاثف|water cycle).*")){
                document=Studio.page(asset("cycle.txt"));history.clear();pendingRating=-1;title="رحلة قطرة ماء";
                notice("نموذج تعليمي محلي. قيم الانتقال افتراضية.");preview();return;
            }
            JSONObject spec=Instant.scene(idea,asset("scenes.json"));
            if(spec!=null){
                document=Scene.render(asset("atlas.txt"),spec);title=spec.getString("title");
            }else if(Instant.clean(idea).matches("(?s).*(طاقة حرك|مسافة|حركة منتظمة|كثافة|مستطيل|نيوتن|تسارع).*")){
                document=Studio.page(asset("local.txt").replace("__IDEA__",JSONObject.quote(idea).replace("<","\\u003c")));title="تمارين حسابية";
            }else{
                mode.setSelection(0);game.setChecked(false);
                new AlertDialog.Builder(this).setTitle("لا توجد محاكاة محلية مطابقة")
                .setMessage("يمكنك إنشاء نشاط من ثلاثة مواقف عبر الإنترنت أو تسجيل قياساتك بنفسك دون اتصال.")
                .setPositiveButton("حصة الموقع",(d,i)->guest()).setNeutralButton("دفتر القياسات",(d,i)->journal()).setNegativeButton("رجوع",null).show();return;
            }
            history.clear();pendingRating=-1;notice("تشغيل محلي. راجع القيم، استخدمنا أمثلة للمدخلات غير المذكورة.");preview();
        }catch(Exception e){notice(describe(e));toast(describe(e));}
    }
    void guest(){
        if(working)return;
        String idea=prompt.getText().toString().trim();
        if(idea.length()<4||idea.length()>3450){notice("اكتب فكرة بين ٤ و٣٤٥٠ حرفاً.");return;}
        if(game.isChecked()){notice("حصة الموقع للتجارب المفتوحة. ألغِ خيار الأسئلة الخمسة أو استخدم حسابك.");return;}
        boolean guided=mode.getSelectedItemPosition()==0,useSpec=mode.getSelectedItemPosition()==1;
        String lesson=stage.getSelectedItem().toString()+" — تجربة تعليمية: "+idea;
        new AlertDialog.Builder(this).setTitle("إنشاء عبر الموقع")
          .setMessage("سيُرسل الوصف إلى خادم المختبر ومزوّد الضيوف. لا تُدخل بيانات شخصية. لن يُستخدم مفتاحك.")
          .setNegativeButton("إلغاء",null).setPositiveButton("إنشاء",(d,i)->job("جارٍ التوليد عبر حصة الموقع…",()->{
            String result=shared(null,lesson,useSpec,guided);
            String doc=guided?Instant.page(asset("inquiry.txt"),result):useSpec?Scene.render(asset("atlas.txt"),Scene.parse(result)):Studio.page(result);
            ui(()->{history.clear();pendingRating=-1;document=doc;title=idea.substring(0,Math.min(50,idea.length()));
                notice("وصلت التجربة من حصة الموقع. راجعها قبل العرض.");preview();});
          },true)).show();
    }
    String shared(String instructions,String input)throws Exception{
        return shared(instructions,input,false,false);
    }
    String shared(String instructions,String input,boolean useSpec,boolean guided)throws Exception{
        boolean guest=instructions==null;
        String session=prefs.getString("mobileSession","");
        if(session.isEmpty()){
            java.net.HttpURLConnection c=(java.net.HttpURLConnection)new java.net.URL(SITE+"api/health").openConnection();
            api.live=c;c.setInstanceFollowRedirects(false);c.setConnectTimeout(12000);c.setReadTimeout(12000);c.setUseCaches(false);
            try{
                if(c.getResponseCode()!=200)throw new Accounts.Notice("تعذر بدء جلسة المختبر.");
                JSONObject state=new JSONObject(Accounts.read(c.getInputStream()));
                if(!guest&&!state.optBoolean("mobileGemini"))
                    throw new Accounts.Notice("Gemini المشترك غير مفعّل. اضغط «إنشاء عبر حصة الموقع بلا حساب» أو اربط مفتاحك.");
                String cookie=c.getHeaderField("Set-Cookie");
                if(cookie==null)throw new Accounts.Notice("لم تصل جلسة المختبر.");
                session=cookie.split(";",2)[0];
                Accounts.require(session.matches("__Host-lab-id=[0-9a-f]{64}"));
                prefs.edit().putString("mobileSession",session).apply();
            }finally{c.disconnect();}
        }
        java.net.HttpURLConnection c=(java.net.HttpURLConnection)new java.net.URL(SITE+(guest?"api/generate":"api/mobile")).openConnection();
        api.live=c;c.setInstanceFollowRedirects(false);c.setConnectTimeout(12000);c.setReadTimeout(117000);
        c.setRequestMethod("POST");c.setDoOutput(true);c.setRequestProperty("Cookie",session);
        c.setRequestProperty("Origin",SITE.substring(0,SITE.length()-1));
        c.setRequestProperty("Content-Type","application/json");
        try{
            JSONObject payload=guest?new JSONObject().put("mode","guest").put("format",guided?"activity":useSpec?"spec":"html").put("prompt",input):new JSONObject().put("input",input).put("instructions",instructions);
            byte[] data=payload.toString().getBytes(UTF_8);
            c.setFixedLengthStreamingMode(data.length);
            try(OutputStream out=c.getOutputStream()){out.write(data);}
            int code=c.getResponseCode();
            if(code==428)prefs.edit().remove("mobileSession").apply();
            if(code==503)prefs.edit().remove("mobileSession").apply();
            if(code!=200&&c.getErrorStream()!=null){
                String message="";
                try{message=new JSONObject(Accounts.read(c.getErrorStream())).optString("error","");}catch(Exception ignored){}
                if(!message.isEmpty()&&message.length()<350)throw new Accounts.Notice(message);
            }
            if(code!=200)throw new Accounts.Notice(code==429?"طلب آخر قيد التنفيذ أو نفدت حصة Gemini.":code==503?"Gemini المشترك غير متاح (503). اختر حساباً شخصياً من حساباتي.":"تعذّر استخدام المشترك ("+code+"). اختر حساباً شخصياً.");
            JSONObject answer=new JSONObject(Accounts.read(c.getInputStream()));
            if(guided)return answer.getJSONObject("activity").toString();
            if(useSpec){
                if(!answer.has("spec"))throw new Accounts.Notice("خادم الموقع لم يفعّل الوضع الهجين بعد. استخدم حسابك أو HTML الحر.");
                return answer.getJSONObject("spec").toString();
            }
            return answer.getString(guest?"html":"text");
        }finally{c.disconnect();}
    }
    void create(){if(generating){if(SystemClock.elapsedRealtime()-started>900)stopGeneration();return;}request(null,null,null);}
    void probe(){
        if(working)return;
        String id=provider;
        if(!SHARED.equals(id)&&!prefs.contains(id)){choose();return;}
        new AlertDialog.Builder(this).setTitle("اختبار "+id)
          .setMessage("سيُرسل وصف دارة اختبار فقط إلى هذه الخدمة. يُحتسب من حصتك ولا يرسل درساً أو ملفات.")
          .setNegativeButton("إلغاء",null).setPositiveButton("اختبار",(d,i)->{
            int pick=pickModel();
            job("اختبار توليد عبر "+id+"…",()->{
                try{
                    String rule=asset("rules.txt"),question="قانون أوم عند 12 فولت ومقاومة 6 أوم";
                    JSONObject t=SHARED.equals(id)?null:ready(id);
                    if(active!=Thread.currentThread())return;
                    String answer=SHARED.equals(id)?shared(rule,question):api.generate(t,rule,question,pick);
                    JSONObject check=Scene.parse(answer);
                    if(!"ohm".equals(check.getString("scene"))||check.getDouble("a")!=12||check.getDouble("b")!=6)
                        throw new Accounts.Notice("وصلت بيانات لا تطابق الدارة المطلوبة.");
                    String doc=Scene.render(asset("atlas.txt"),check);
                    ui(()->{history.clear();pendingRating=-1;title="اختبار قانون أوم";document=doc;preview();});
                    String result="وصلت تجربة أوم. تحقق من ظهور 2 A.";
                    ui(()->notice(id+" • "+result));
                }catch(Exception e){throw new Accounts.Notice(id+" • "+describe(e));}
            },true);
          }).show();
    }
    JSONObject ready(String id)throws Exception{
        JSONObject t=token(id);
        if(id.equals(CHAT)&&t.getLong("expiry")<System.currentTimeMillis()+90000){
            if(!t.has("refresh_token"))throw new Accounts.Notice("انتهت الجلسة. جدّد ربط ChatGPT من حساباتي.");
            t=api.refresh(t);saveToken(id,t);
        }
        return t;
    }
    void request(String previous,String change,String name){
        boolean editing=previous!=null;
        if(working)return;
        String id=provider,idea=editing?change:prompt.getText().toString().trim();
        if(!SHARED.equals(id)&&!prefs.contains(id)){choose();return;}
        if((!editing&&idea.length()<4)||idea.length()>3500){notice("اكتب وصفاً بين 4 و3500 حرف.");return;}
        boolean quiz=!editing&&game.isChecked();
        boolean guided=!editing&&!quiz&&mode.getSelectedItemPosition()==0;
        boolean structured=!editing&&!quiz&&mode.getSelectedItemPosition()==1;
        String gradeName=stage.getSelectedItem().toString();
        int grade=stage.getSelectedItemPosition();
        int pick=pickModel();
        boolean router=id.equals(ROUTER);
        String modelName=router?Lesson.FREE[pick]:id.equals(Accounts.GEM)?Accounts.FLASH:id;
        String instructions=(quiz?Lesson.GAME:design)+Lesson.brief(idea,grade,quiz)+(editing?Studio.EDIT:"");
        prefs.edit().putInt("grade",grade).remove("next").apply();
        job("جارٍ إنشاء التجربة عبر "+modelName+"…",()->{
            try {
            JSONObject t=SHARED.equals(id)?null:ready(id);
            if(active!=Thread.currentThread())return;
            String input=editing?"التعديل المطلوب من المعلم\n"+change+"\nالصفحة السابقة\n"+previous:idea;
            String rules=guided?asset("activity.txt"):structured?asset("rules.txt"):instructions;
            if(structured||guided)input=gradeName+" — "+input;
            String raw=SHARED.equals(id)?shared(rules,input):api.generate(t,rules,input,pick);
            String fragment=quiz?Lesson.game(raw,asset("game.txt")):raw;

            String doc=guided?Instant.page(asset("inquiry.txt"),raw):structured?Scene.render(asset("atlas.txt"),Scene.parse(raw)):wrap(fragment);
            if(active!=Thread.currentThread())return;
            String served=router?t.optString("served",""):modelName;
            int servedIndex=router?Arrays.asList(Lesson.FREE).indexOf(served):-1;
            if(servedIndex>=0)rank(servedIndex,1);
            ui(()->{if(editing)history.changed(previous);else history.clear();pendingRating=servedIndex;document=doc;title=editing?name:idea.substring(0,Math.min(50,idea.length()));notice("تم التوليد عبر "+(served.isEmpty()?id:served)+". راجع التجربة قبل التدريس.");preview();});
            }catch(Exception e){
                if(active!=Thread.currentThread())return;
                if(router)rank(pick,-2);
                if(!automatic()||linked().size()<2){
                    if(router)throw new Accounts.Notice((describe(e))+" في المحاولة التالية سيُستخدم "+Lesson.FREE[pickModel()]);
                    throw new Accounts.Notice(id+" • "+describe(e));
                }
                String next=Accounts.next(id,linked());
                String reason=describe(e);
                ui(()->{select(next);notice(id+" — "+reason+" المحاولة التالية عبر "+next+" عند ضغطك. لم يُرسل طلب آخر.");});
            }
        },true);
    }
    static String wrap(String raw)throws Exception{return Studio.page(raw);}
    void revise(Dialog preview,String doc,String name){
        String marker="const spec=";
        int pos=doc.indexOf(marker);
        if(pos>=0&&doc.contains("مختبر الاستكشاف")){
            try{
                JSONObject spec=Scene.parse(doc.substring(pos+marker.length(),doc.indexOf(";\nconst $=",pos)));
                LinearLayout fields=new LinearLayout(this);fields.setOrientation(LinearLayout.VERTICAL);
                EditText[] inputs=new EditText[4];String[] keys={"title","goal","a","b"};
                for(int i=0;i<4;i++){inputs[i]=new EditText(this);inputs[i].setText(spec.get(keys[i]).toString());add(fields,inputs[i]);}
                AlertDialog dialog=new AlertDialog.Builder(this).setTitle("تعديل محلي").setMessage("العنوان، سؤال الاستكشاف، ثم قيمتا البداية بترتيب المنزلقات.").setView(fields).setPositiveButton("تطبيق",null).setNegativeButton("إلغاء",null).show();
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
                    try{
                        for(int i=0;i<4;i++){String value=inputs[i].getText().toString().trim();if(i<2)spec.put(keys[i],value);else spec.put(keys[i],Double.parseDouble(value));}
                        String revised=Scene.render(asset("atlas.txt"),Scene.parse(spec.toString()));
                        history.changed(doc);document=revised;dialog.dismiss();preview.dismiss();preview();
                    }catch(Exception e){toast("تحقق من النصوص وحدود القيم.");}
                });return;
            }catch(Exception ignored){}
        }
        if(!SHARED.equals(provider)&&!prefs.contains(provider)){preview.dismiss();notice("اربط حساباً ثم افتح آخر تجربة لتعديلها.");choose();return;}
        EditText text=new EditText(this);text.setMinLines(2);text.setMaxLines(5);
        text.setHint("مثلاً أضف رسماً بيانياً حيّاً وتحدياً أصعب");
        AlertDialog edit=new AlertDialog.Builder(this).setTitle("تعديل التجربة")
            .setMessage("سيُرسل كود التجربة كاملاً مع تعديلك إلى "+provider+". تبقى النسخة السابقة متاحة للتراجع.")
            .setView(text).setPositiveButton("تطبيق",null).setNegativeButton("إلغاء",null).show();
        Button send=edit.getButton(AlertDialog.BUTTON_POSITIVE);
        Runnable timer=new Runnable(){public void run(){
            if(!edit.isShowing())return;
            send.setEnabled(!working);
            send.setText("تطبيق");
            handler.postDelayed(this,500);
        }};timer.run();
        send.setOnClickListener(v->{
            String change=text.getText().toString().trim();
            if(change.isEmpty()||change.length()>3500){toast("اكتب التعديل في 3500 حرف كحد أقصى");return;}
            if(working)return;
            edit.dismiss();preview.dismiss();request(doc,change,name);
        });
    }
    void preview(){
        Dialog dialog=new Dialog(this,android.R.style.Theme_Material_Light_NoActionBar);
        LinearLayout box=new LinearLayout(this);box.setOrientation(LinearLayout.VERTICAL);box.setFitsSystemWindows(true);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);box.setPadding(dp(8),dp(10),dp(8),dp(10));
        LinearLayout bar=new LinearLayout(this);add(box,bar);
        String doc=document, name=title;
        button(bar,"رجوع",Color.WHITE,dialog::dismiss);
        button(bar,"حفظ",GREEN,()->{
            EditText input=new EditText(this);input.setText(name);
            new AlertDialog.Builder(this).setTitle("اسم التجربة").setView(input).setPositiveButton("حفظ",(d,i)->{
                String file="lab-"+UUID.randomUUID();
                try(FileOutputStream out=openFileOutput(file,MODE_PRIVATE)){
                    out.write(doc.getBytes(UTF_8));prefs.edit().putString(file,input.getText().toString()).putString("last",file).apply();toast("تم الحفظ في تجاربي");
                }catch(Exception e){toast("تعذّر الحفظ");}
            }).show();
        });
        button(bar,"تصدير HTML",BLUE,()->{
            exported=doc;
            startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("text/html").putExtra(Intent.EXTRA_TITLE,"experiment.html"),7);
        });
        if(pendingRating>=0){
            int index=pendingRating;pendingRating=-1;
            Button rate=button(box,"تقييم التجربة  •  "+Lesson.FREE[index],Color.WHITE,()->{
                new AlertDialog.Builder(this).setTitle("هل نفّذت التجربة المطلوب؟")
                .setItems(new String[]{"نعم، فضّل هذا النموذج","لا، جرّب نموذجاً آخر في الطلب التالي"},(d,i)->{
                    if(box.getTag()!=null)return;
                    box.setTag(Boolean.TRUE);rank(index,i==0?2:-4);toast("حُفظ التقييم على جهازك");
                    box.getChildAt(1).setVisibility(View.GONE);
                }).show();
            });
            rate.setTextSize(13);
        }
        LinearLayout tools=new LinearLayout(this);add(box,tools);
        button(tools,"تعديل",BLUE,()->revise(dialog,doc,name));
        button(tools,"تراجع",Color.WHITE,()->{dialog.dismiss();document=history.move(doc,true);preview();}).setEnabled(!history.past.isEmpty());
        button(tools,"إعادة",Color.WHITE,()->{dialog.dismiss();document=history.move(doc,false);preview();}).setEnabled(!history.future.isEmpty());
        WebView w=new WebView(this);
        Button exit=button(box,"إنهاء العرض",Color.WHITE,()->{
            bar.setVisibility(View.VISIBLE);tools.setVisibility(View.VISIBLE);
            if(box.getChildAt(1)!=tools&&box.getTag()==null)box.getChildAt(1).setVisibility(View.VISIBLE);
            box.getChildAt(box.getChildCount()-2).setVisibility(View.GONE);
        });
        exit.setVisibility(View.GONE);
        button(tools,"عرض",GREEN,()->{
            exit.setVisibility(View.VISIBLE);
            bar.setVisibility(View.GONE);tools.setVisibility(View.GONE);
            if(box.getChildAt(1)!=tools)box.getChildAt(1).setVisibility(View.GONE);
        });
        dialog.setOnKeyListener((d,key,event)->{
            if(key!=KeyEvent.KEYCODE_BACK||tools.getVisibility()!=View.GONE)return false;
            if(event.getAction()==KeyEvent.ACTION_UP)exit.performClick();
            return true;
        });
        WebSettings s=w.getSettings();s.setAllowFileAccess(false);s.setAllowContentAccess(false);s.setBlockNetworkLoads(true);
        s.setJavaScriptEnabled(true);s.setDomStorageEnabled(false);s.setSupportMultipleWindows(false);
        w.setWebChromeClient(new WebChromeClient(){
            boolean told;
            @Override public boolean onConsoleMessage(ConsoleMessage m){
                if(!told&&m.messageLevel()==ConsoleMessage.MessageLevel.ERROR){told=true;toast("خطأ في تشغيل التجربة عند السطر "+m.lineNumber());}
                return true;
            }
        });
        w.setWebViewClient(new WebViewClient(){
            public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest req){return true;}
        });
        w.loadData(Base64.getEncoder().encodeToString(doc.getBytes(UTF_8)),"text/html","base64");
        box.addView(w,new LinearLayout.LayoutParams(-1,0,1));dialog.setContentView(box);
        dialog.setOnDismissListener(d->{box.removeView(w);w.destroy();});dialog.show();
    }
    @Override protected void onActivityResult(int code,int result,Intent data){
        super.onActivityResult(code,result,data);
        if(code!=7||result!=RESULT_OK||data==null||exported==null)return;
        try(OutputStream out=getContentResolver().openOutputStream(data.getData())){
            String html="<!doctype html><meta charset=utf-8><meta name=viewport content='width=device-width,initial-scale=1'><body style='margin:0'><iframe sandbox='allow-scripts' style='border:none;width:100%;height:100vh' srcdoc=\""+android.text.TextUtils.htmlEncode(exported)+"\"></iframe>";
            out.write(html.getBytes(UTF_8));toast("تم تصدير التجربة");
        }catch(Exception e){toast("تعذّر التصدير");}
    }
    void library(){
        ArrayList<String> files=new ArrayList<>(),names=new ArrayList<>();
        for(String file:fileList())if(file.startsWith("lab-")){files.add(file);names.add(prefs.getString(file,"تجربة"));}
        if(files.isEmpty()){toast("لم تحفظ أي تجربة بعد");return;}
        new AlertDialog.Builder(this).setTitle("تجاربي").setItems(names.toArray(new String[0]),(d,i)->load(files.get(i))).show();
    }
    void load(String file){
        try{document=Accounts.read(openFileInput(file));history.clear();title=prefs.getString(file,"تجربة");preview();}
        catch(Exception e){toast("تعذّر فتح التجربة");}
    }
}
