from pathlib import Path
import shutil
import re

root=Path("jkpro")
src=root/"app/src/main/java/com/jk/modelypilot"
src.mkdir(parents=True,exist_ok=True)
for name in ("TeslaVault.java","TeslaBridge.java","TeslaActivity.java"):
    shutil.copyfile(Path("addons")/name,src/name)

main=src/"MainActivity.java"
data=main.read_text(encoding="utf-8")
old='        add(body,button("공식 Tesla 앱 열기",false,this::openTeslaApp),4,4);'
assert old in data,"Can't locate vehicle app actions"
data=data.replace(old,
    '        add(body,button("🚗 Tesla 실시간 연동 및 원격 제어",true,()->startActivity(new Intent(this,TeslaActivity.class))),4,7);\n'+old)
main.write_text(data,encoding="utf-8")

manifest=root/"app/src/main/AndroidManifest.xml"
m=manifest.read_text(encoding="utf-8")
marker='        <service android:name=".DriveService"'
assert marker in m
activity='''        <activity android:name=".TeslaActivity" android:exported="true">
            <intent-filter android:autoVerify="false">
                <action android:name="android.intent.action.VIEW" />
                <category android:name="android.intent.category.DEFAULT" />
                <category android:name="android.intent.category.BROWSABLE" />
                <data android:scheme="com.jk.modelypilot.ultimate" android:path="/oauth" />
            </intent-filter>
        </activity>
'''
m=m.replace(marker,activity+marker)\nm=m.replace("com.jk.modelypilot.ultimate", "com.jk.modelypilot.connected")
manifest.write_text(m,encoding="utf-8")

gradle=root/"app/build.gradle"
b=gradle.read_text(encoding="utf-8")
b=b.replace("versionCode 30","versionCode 40").replace("versionName '3.0.0-ultimate'","versionName '4.0.0-connected'")
b=b.replace("com.jk.modelypilot.ultimate","com.jk.modelypilot.connected")\ngradle.write_text(b,encoding="utf-8")
print("Tesla bridge, OAuth callback, vehicle controls and v4 navigation added.")
