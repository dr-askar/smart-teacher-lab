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
    static final int BLUE=0xff174cc7, INK=0xff132843, GREEN=0xff086956, BG=0xfff3f6fc;
    static final String CHAT="ChatGPT", ROUTER="OpenRouter";
    static final String SITE="https://smart-teacher-lab.dr-m-askar.workers.dev/";
    SharedPreferences prefs;
    Accounts api=new Accounts();
    TextView badge,status,clock;
    EditText prompt;
    Button generate,accounts;
    LinearLayout root;
    String provider,document,title,exported,design;
    volatile Accounts.Flow flow;
    volatile boolean dead;
    static volatile boolean working;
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
        provider=prefs.getString("active",CHAT);
        if(!prefs.contains("host"))prefs.edit().putString("host","urn:uuid:"+UUID.randomUUID()).commit();
        ScrollView scroll=new ScrollView(this);scroll.setFitsSystemWindows(true);scroll.setBackgroundColor(BG);
        scroll.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(14),dp(18),dp(14),dp(18));scroll.addView(root);setContentView(scroll);
        label("مختبر المعلم الذكي",25,INK).setTypeface(Typeface.DEFAULT_BOLD);
        badge=label("",15,GREEN);
        accounts=button(root,"حسابات التوليد",Color.WHITE,this::choose);
        label("ماذا تريد أن يجرّب طلابك؟",18,INK).setTypeface(Typeface.DEFAULT_BOLD);
        prompt=new EditText(this);prompt.setMinLines(4);prompt.setMaxLines(7);
        prompt.setGravity(Gravity.TOP|Gravity.START);prompt.setBackground(bg(Color.WHITE,14));
        prompt.setPadding(dp(14),dp(12),dp(14),dp(12));prompt.setTextSize(16);prompt.setTextColor(INK);
        prompt.setHint("مثلاً، محاكاة لدورة الماء مع التحكم بحرارة الشمس ومراقبة تكوّن السحب.");
        prompt.setText(prefs.getString("draft",""));add(root,prompt);
        generate=button(root,"إنشاء التجربة",BLUE,this::create);
        status=label("يمكنك تشغيل مثال جاهز دون حساب أو إنترنت.",15,INK);
        clock=label("",13,0xff536881);
        LinearLayout r=row();button(r,"تجاربي",GREEN,this::library);button(r,"عرض آخر تجربة",Color.WHITE,()->{
            if(document!=null)preview();else if(prefs.contains("last"))load(prefs.getString("last",""));else toast("لم تحفظ تجربة بعد");
        });
        label("جرّب الآن دون اتصال",16,INK);
        r=row();button(r,"قانون أوم",Color.WHITE,()->example("ohm","قانون أوم"));
        button(r,"مقياس pH",Color.WHITE,()->example("ph","مقياس pH"));
        button(r,"المنطق",Color.WHITE,()->example("logic","البوابات المنطقية"));
        button(root,"نسخ ولصق  •  ChatGPT  /  Gemini  /  Grok",Color.WHITE,this::manual);
        button(root,"المختبر على الويب  •  وضع الضيف",Color.WHITE,()->open(SITE));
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
            toast("وصل رابط أو نص فقط. انسخ كود HTML كاملاً ثم الصقه في المختبر.");return;
        }
        String source=value.toString();
        new AlertDialog.Builder(this).setTitle("معاينة الكود المشارَك؟")
            .setMessage("شغّل فقط كوداً من مصدر تثق به. ستفتح التجربة محلياً دون اتصال بالشبكة.")
            .setNegativeButton("إلغاء",null).setPositiveButton("معاينة",(d,i)->{
                try{document=wrap(source);title="تجربة مشارَكة";preview();}
                catch(Exception e){toast("لم يصل كود كامل. انسخ HTML والصقه يدوياً.");}
            }).show();
    }
    String asset(String file)throws Exception{return Accounts.read(getAssets().open(file));}
    void example(String file,String name){try{document=asset(file+".html");title=name;preview();}catch(Exception e){toast("تعذر فتح المثال");}}
    void open(String url){
        try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE));}
        catch(Exception e){toast("تعذّر فتح المتصفح");}
    }
    @Override protected void onPause(){prefs.edit().putString("draft",prompt.getText().toString()).apply();super.onPause();}
    @Override protected void onDestroy(){
        dead=true;handler.removeCallbacksAndMessages(null);cancel();super.onDestroy();
    }
    void cancel(){try{if(flow!=null)flow.close();}catch(Exception ignored){}}
    long left(){return Math.max(0,(prefs.getLong("next",0)-System.currentTimeMillis()+999)/1000);}
    final Runnable tick=new Runnable(){public void run(){
        if(dead)return;
        long sec=left();
        boolean linked=prefs.contains(provider);
        badge.setText(linked?"الحساب المستخدم  •  "+provider:"تجارب جاهزة  •  اختر حسابك للتوليد");
        generate.setText(working?"جارٍ تنفيذ الطلب…":linked?"إنشاء عبر "+provider:"ربط حساب للتوليد");
        generate.setEnabled(!working&&sec==0);generate.setAlpha(generate.isEnabled()?1f:.58f);
        accounts.setText(flow!=null?"إلغاء انتظار تسجيل الدخول":"إدارة الحسابات");
        clock.setText(sec>0?"المحاولة التالية بعد "+sec+" ثانية":"محاولة واحدة كل دقيقة على هذا الجهاز");
        handler.postDelayed(this,500);
    }};
    interface Task {void run()throws Exception;}
    void job(String message,Task task){
        if(working)return;
        working=true;notice(message);
        new Thread(()->{
            try{task.run();}
            catch(Exception e){
                String msg=e instanceof Accounts.Notice?e.getMessage():e instanceof java.net.SocketTimeoutException?
                    "انتهت مهلة الاتصال. حاول مجدداً.":"لم تكتمل العملية. تحقق من الإنترنت أو أعد الربط.";
                ui(()->notice(msg));
            }finally{flow=null;working=false;}
        }).start();
    }
    void ui(Runnable fn){runOnUiThread(()->{if(!dead)fn.run();});}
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
    void select(String id){provider=id;prefs.edit().putString("active",id).apply();}
    void choose(){
        if(flow!=null){cancel();return;}
        if(working){toast("انتظر اكتمال الطلب");return;}
        String[] ids={CHAT,ROUTER};
        String[] labels=new String[2];
        for(int i=0;i<2;i++)labels[i]=ids[i]+(prefs.contains(ids[i])?"  •  مرتبط":"  •  ربط الحساب");
        new AlertDialog.Builder(this).setTitle("حسابات التوليد").setItems(labels,(d,i)->manage(ids[i])).show();
    }
    void manage(String id){
        boolean chat=id.equals(CHAT),linked=prefs.contains(id);
        AlertDialog.Builder a=new AlertDialog.Builder(this).setTitle(id);
        if(!linked){
            a.setMessage(chat?"ربط تجريبي عبر متصفح الهاتف. بعد موافقتك تستهلك التجارب من حصة اشتراكك المؤهّل. ارجع إلى التطبيق بعد الموافقة.":"اختر Google أو حسابك في OpenRouter. يستخدم التطبيق النماذج المجانية فقط. ارجع إلى التطبيق بعد الموافقة.");
            a.setPositiveButton(chat?"متابعة مع ChatGPT":"متابعة مع OpenRouter",(d,i)->login(id,false));
            a.setNegativeButton("إلغاء",null);
        }else{
            a.setItems(new String[]{"استخدام هذا الحساب",chat?"تجديد التفويض":"إدارة التفويض في OpenRouter",
                chat?"إدارة استخدام ChatGPT":"فتح OpenRouter","فصل الحساب"},(d,i)->{
                if(i==0){select(id);notice("سيتم إرسال وصف التجربة إلى "+id);}
                if(i==1){if(chat)login(id,true);else open("https://openrouter.ai/keys");}
                if(i==2)open(chat?"https://chatgpt.com/#settings/Usage":"https://openrouter.ai/");
                if(i==3)job("جارٍ الفصل…",()->{
                    boolean revoked=false;
                    try{if(chat){api.revoke(token(id));revoked=true;}}catch(Exception ignored){}
                    prefs.edit().remove(id).commit();
                    String msg=revoked?"تم فصل الحساب.":"تم الفصل محلياً. ألغِ التفويض أيضاً من إعدادات "+id;
                    ui(()->{if(id.equals(provider))select(chat?ROUTER:CHAT);notice(msg);});
                });
            });
        }
        a.show();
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
    void create(){
        if(working||left()>0)return;
        String id=provider,idea=prompt.getText().toString().trim();
        if(!prefs.contains(id)){choose();return;}
        if(idea.length()<12||idea.length()>3500){notice("اكتب وصفاً بين 12 و3500 حرف.");return;}
        prefs.edit().putLong("next",System.currentTimeMillis()+60000).commit();
        job("جارٍ إنشاء التجربة عبر "+id+"…",()->{
            JSONObject t=token(id);
            if(id.equals(CHAT)&&t.getLong("expiry")<System.currentTimeMillis()+90000){
                t=api.refresh(t);saveToken(id,t);
            }
            String doc=wrap(api.generate(t,design,idea));
            ui(()->{document=doc;title=idea.substring(0,Math.min(50,idea.length()));notice("تم التوليد عبر "+id+". راجع التجربة قبل التدريس.");preview();});
        });
    }
    void manual(){
        new AlertDialog.Builder(this).setTitle("استخدم حسابك بالنسخ واللصق")
        .setItems(new String[]{"نسخ الطلب وفتح ChatGPT","نسخ الطلب وفتح Gemini","نسخ الطلب وفتح Grok","لصق كود التجربة"},(d,i)->{
            if(i<3){
                String idea=prompt.getText().toString().trim();if(idea.isEmpty()){toast("اكتب فكرتك أولاً");return;}
                ((ClipboardManager)getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("طلب التجربة",design+"\n"+idea));
                toast("الصق الطلب ثم شارك الكود مع المختبر أو انسخه.");
                open(new String[]{"https://chatgpt.com/","https://gemini.google.com/app","https://grok.com/"}[i]);
            }else{
                EditText e=new EditText(this);e.setHint("HTML");e.setMaxLines(6);
                new AlertDialog.Builder(this).setTitle("الصق الكود هنا").setView(e).setPositiveButton("عرض",(x,y)->{
                    try{document=wrap(e.getText().toString());title="تجربة مستوردة";preview();}catch(Exception ex){toast("تأكد من نسخ كامل كود التجربة");}
                }).show();
            }
        }).show();
    }
    static String wrap(String raw)throws Exception{
        if(raw.length()>120000)throw new Accounts.Notice("التجربة كبيرة جداً.");
        String html=raw.trim().replaceFirst("(?is)^.*?\\x60{3}(?:html)?\\s*","").replaceFirst("(?s)\\x60{3}.*$","");
        String low=html.toLowerCase(Locale.ROOT);
        if(!low.contains("</script>")||!low.matches("(?s).*<(input|button|select|canvas)\\b.*")||
            low.matches("(?s).*<(iframe|embed|object|base|form|link)\\b.*"))throw new Accounts.Notice("الكود غير مكتمل أو يحتاج موارد خارجية.");
        return "<!doctype html><html lang='ar' dir='rtl'><meta charset='utf-8'><meta name='viewport' content='width=device-width,initial-scale=1'><meta http-equiv='Content-Security-Policy' content=\"default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; img-src data:; form-action 'none'; base-uri 'none'\"><style>body{font:16px sans-serif}*{box-sizing:border-box}</style>"+html+"</html>";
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
        WebView w=new WebView(this);
        WebSettings s=w.getSettings();s.setAllowFileAccess(false);s.setAllowContentAccess(false);s.setBlockNetworkLoads(true);
        s.setJavaScriptEnabled(true);s.setDomStorageEnabled(false);s.setSupportMultipleWindows(false);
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
        try{document=Accounts.read(openFileInput(file));title=prefs.getString(file,"تجربة");preview();}
        catch(Exception e){toast("تعذّر فتح التجربة");}
    }
}
