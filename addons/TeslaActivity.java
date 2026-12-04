package com.jk.modelypilot;

import android.app.*;
import android.content.*;
import android.graphics.Color;
import android.net.Uri;
import android.os.*;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.util.*;

public final class TeslaActivity extends Activity {
    private final int BG=0xff0c1420, PANEL=0xff1d2a3b, GREEN=0xff49dfa4;
    private LinearLayout root;
    private TextView state;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private boolean busy;
    @Override public void onCreate(Bundle b){super.onCreate(b);render();handle(getIntent());}
    @Override protected void onNewIntent(Intent i){super.onNewIntent(i);setIntent(i);handle(i);}
    private void handle(Intent i){
        Uri uri=i==null?null:i.getData();
        if(uri==null||!"com.jk.modelypilot.ultimate".equals(uri.getScheme())||!"/oauth".equals(uri.getPath()))return;
        job("계정 연결 승인 처리",()->{TeslaBridge.callback(this,uri);return "테슬라 연동 승인이 완료되었습니다.";},true);
    }
    private TextView label(String value,int size){TextView t=new TextView(this);t.setText(value);t.setTextColor(Color.WHITE);t.setTextSize(size);t.setPadding(8,10,8,10);return t;}
    private void add(String title,Runnable action){
        Button b=new Button(this);b.setText(title);b.setAllCaps(false);
        b.setTextColor(BG);b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(GREEN));
        b.setOnClickListener(v->{if(!busy)action.run();});root.addView(b,new LinearLayout.LayoutParams(-1,-2));
    }
    private void hint(String t){TextView v=label(t,13);v.setTextColor(0xffadc3d2);root.addView(v);}
    private void render(){
        ScrollView sc=new ScrollView(this);sc.setBackgroundColor(BG);root=new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);root.setPadding(24,25,24,30);sc.addView(root);setContentView(sc);
        root.addView(label("TESLA  /  MODEL Y",25));
        hint("공식 Tesla 계정을 외부 연동 서비스 Teslemetry로 승인해야 합니다. 이 앱은 Tesla 비밀번호를 받지 않습니다.");
        state=label(TeslaBridge.connected(this)?"● 연결 토큰 등록됨 (차량 조회로 확인하세요)":"○ 아직 연결되지 않음",14);root.addView(state);
        add("1. Teslemetry 계정·요금제 안내",()->open("https://teslemetry.com/"));
        add("2. 계정 OAuth 연결 시작 (PKCE)",()->job("보안 로그인 준비",()->TeslaBridge.begin(this),false));
        add("3. Teslemetry 액세스 토큰 직접 등록",this::manualToken);
        add("4. 내 차량 목록 불러오기",()->job("차량 목록 조회",()->showVehicles(TeslaBridge.vehicles(this)),true));
        add("5. 선택한 차량 상태 조회",()->job("상태 조회",()->summary(TeslaBridge.status(this,false)),true));
        add("6. Tesla 가상키 등록 열기",()->open("https://www.tesla.com/_ak/teslemetry.com"));
        hint("원격 명령 전 Tesla 공식 앱에서 Teslemetry 가상키를 차량에 추가해야 합니다. 외부 서비스 요금 및 요청 수 제한이 적용될 수 있습니다.");
        TextView vin=label("선택 VIN: "+getSharedPreferences("pilot",MODE_PRIVATE).getString("selected_tesla_vin","없음"),14);root.addView(vin);
        add("선택 VIN 수동 입력 (본인 차량만)",this::setVin);
        root.addView(label("차량 원격 제어 (실행 전 확인)",20));
        commandButton("문 잠금","door_lock",null);
        commandButton("문 잠금 해제","door_unlock",null);
        commandButton("공조 켜기","auto_conditioning_start",null);
        commandButton("공조 끄기","auto_conditioning_stop",null);
        commandButton("충전 시작","charge_start",null);
        commandButton("충전 중지","charge_stop",null);
        commandButton("충전구 열기","charge_port_door_open",null);
        commandButton("충전구 닫기","charge_port_door_close",null);
        add("충전 한도 변경",this::limit);
        commandButton("라이트 점멸","flash_lights",null);
        commandButton("경적 울리기","honk_horn",null);
        add("연동 끊기 및 인증정보 삭제",()->new AlertDialog.Builder(this)
          .setTitle("Tesla 연결 삭제").setMessage("이 기기의 연동 토큰을 삭제합니다. 외부 서비스의 연결은 Teslemetry와 Tesla 계정에서도 해제할 수 있습니다.")
          .setNegativeButton("취소",null).setPositiveButton("삭제",(d,w)->{TeslaBridge.disconnect(this);render();}).show());
        hint("개인 테스트판: 원격 제어·연결은 차량 권한, 테슬라 상태, Teslemetry 사용 조건에 따라 실패할 수 있습니다. 차량이 이동 중일 때 조작하지 마세요.");
    }
    private void setVin(){
        EditText v=new EditText(this);v.setText(getSharedPreferences("pilot",MODE_PRIVATE).getString("selected_tesla_vin",""));
        new AlertDialog.Builder(this).setTitle("본인 차량 VIN").setView(v).setNegativeButton("취소",null)
          .setPositiveButton("저장",(d,w)->{String value=v.getText().toString().trim().toUpperCase(Locale.ROOT);
             if(!value.matches("[A-HJ-NPR-Z0-9]{17}")){notifyUser("17자리 VIN을 입력하세요.");return;}
             getSharedPreferences("pilot",MODE_PRIVATE).edit().putString("selected_tesla_vin",value).apply();render();
          }).show();
    }
    private void manualToken(){
        EditText field=new EditText(this);field.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
        field.setHint("Teslemetry access token (차량 비밀번호 아님)");
        new AlertDialog.Builder(this).setTitle("Teslemetry 토큰 등록").setMessage("외부로 보내거나 공유하지 마세요. 토큰은 Android Keystore로 암호화하여 이 기기에만 저장됩니다.")
          .setView(field).setNegativeButton("취소",null).setPositiveButton("저장",(d,w)->{
             String val=field.getText().toString().trim();
             if(val.length()<24){notifyUser("유효한 액세스 토큰이 필요합니다.");return;}
             try{TeslaVault.put(this,"access",val);getSharedPreferences("pilot",MODE_PRIVATE).edit()
               .putLong("tesla_expiry",Long.MAX_VALUE).apply();render();}
             catch(Exception e){notifyUser("토큰 보관 실패");}
          }).show();
    }
    private interface Task{String run() throws Exception;}
    private void job(String title,Task task,boolean display){
        if(busy)return;busy=true;state.setText(title+"...");
        new Thread(()->{
            try {
                String result=task.run();
                ui.post(()->{busy=false;render();
                    if(!display){try{open(result);}catch(Exception ex){notifyUser(ex.getMessage());}}
                    else new AlertDialog.Builder(this).setTitle(title).setMessage(result).setPositiveButton("확인",null).show();
                });
            }catch(Exception e){ui.post(()->{busy=false;render();new AlertDialog.Builder(this)
                .setTitle(title+" 실패").setMessage(e.getMessage()).setPositiveButton("확인",null).show();});}
        },"tesla-task").start();
    }
    private String showVehicles(JSONObject result){
        JSONArray list=result.optJSONArray("response");if(list==null)list=result.optJSONArray("items");
        if(list==null||list.length()==0)return "연결된 차량을 찾지 못했습니다. Teslemetry 승인 상태를 확인하세요.";
        StringBuilder sb=new StringBuilder("내 차량 "+list.length()+"대\n");
        for(int i=0;i<list.length();i++){
            JSONObject car=list.optJSONObject(i);if(car==null)continue;
            String v=car.optString("vin","");
            sb.append(car.optString("display_name","Tesla")).append("  ").append(v).append("\n");
            if(list.length()==1&&v.matches("[A-HJ-NPR-Z0-9]{17}"))
                getSharedPreferences("pilot",MODE_PRIVATE).edit().putString("selected_tesla_vin",v).apply();
        }
        sb.append("\n차량 1대면 자동 선택됩니다. 여러 대라면 VIN을 선택해 주세요.");
        return sb.toString();
    }
    private String summary(JSONObject result){
        JSONObject data=result.optJSONObject("response");if(data==null)data=result;
        JSONObject charge=data.optJSONObject("charge_state"),climate=data.optJSONObject("climate_state"),vehicle=data.optJSONObject("vehicle_state");
        StringBuilder b=new StringBuilder();
        b.append("차량 상태: ").append(data.optString("state","조회 완료")).append("\n");
        if(charge!=null)b.append("배터리: ").append(charge.optString("battery_level","-")).append("%\n")
           .append("충전 상태: ").append(charge.optString("charging_state","-")).append("\n")
           .append("충전 한도: ").append(charge.optString("charge_limit_soc","-")).append("%\n")
           .append("표시 주행거리: ").append(charge.optString("battery_range","-")).append(" mi (API 원단위)\n");
        if(climate!=null)b.append("실내 온도: ").append(climate.optString("inside_temp","-")).append("°C\n")
            .append("공조 켜짐: ").append(climate.optString("is_climate_on","-")).append("\n");
        if(vehicle!=null)b.append("문 잠김: ").append(vehicle.optString("locked","-")).append("\n")
            .append("총 주행거리: ").append(vehicle.optString("odometer","-")).append(" mi (API 원단위)\n");
        if(charge==null&&climate==null&&vehicle==null)b.append("세부 항목이 없습니다. 연결 권한 및 차량 상태를 확인하세요.");
        return b.toString();
    }
    private void commandButton(String title,String cmd,JSONObject body){
        add(title,()->new AlertDialog.Builder(this).setTitle(title).setMessage("선택한 차량에 원격 명령을 보냅니다. 계속할까요?")
          .setNegativeButton("취소",null).setPositiveButton("실행",(d,w)->job(title,()->{
              JSONObject r=TeslaBridge.command(this,cmd,body);
              JSONObject response=r.optJSONObject("response");
              if(response!=null&&!response.optBoolean("result",true))throw new IllegalStateException(response.optString("reason","차량 명령 실패"));
              return r.toString(2);
          },true)).show());
    }
    private void limit(){
        EditText e=new EditText(this);e.setInputType(InputType.TYPE_CLASS_NUMBER);e.setHint("50 ~ 100");
        new AlertDialog.Builder(this).setTitle("충전 한도 (%)").setView(e).setNegativeButton("취소",null)
          .setPositiveButton("확인",(d,w)->{try{
              int limit=Integer.parseInt(e.getText().toString());
              if(limit<50||limit>100)throw new IllegalArgumentException("50~100 입력");
              commandButtonExecute("충전 한도 "+limit+"%",new JSONObject().put("percent",limit));
          }catch(Exception ex){notifyUser(ex.getMessage());}}).show();
    }
    private void commandButtonExecute(String title,JSONObject body){
        new AlertDialog.Builder(this).setTitle(title).setMessage("차량의 충전 한도를 변경할까요?")
         .setNegativeButton("취소",null).setPositiveButton("실행",(d,w)->job(title,()->TeslaBridge.command(this,"set_charge_limit",body).toString(2),true)).show();
    }
    private void open(String url){
        Intent i=new Intent(Intent.ACTION_VIEW,Uri.parse(url));i.addCategory(Intent.CATEGORY_BROWSABLE);
        try{startActivity(i);}catch(Exception e){notifyUser("브라우저가 필요합니다.");}
    }
    private void notifyUser(String text){Toast.makeText(this,text,Toast.LENGTH_LONG).show();}
}
