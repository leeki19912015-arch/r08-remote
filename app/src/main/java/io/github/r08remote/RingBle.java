package io.github.r08remote;

// Protocol reference: Anezium/R08-Access-Bridge (Apache-2.0).
// AccessBridgeControlProtocol, AccessBridgeHealthBackend and RingHealthBackend.
import android.bluetooth.*;
import android.Manifest;
import android.annotation.SuppressLint;
import android.content.pm.PackageManager;
import android.content.Context;
import android.os.*;
import java.util.*;
import java.util.function.Consumer;

final class RingBle {
    private static final UUID SERVICE = UUID.fromString("6e40fff0-b5a3-f393-e0a9-e50e24dcca9e");
    private static final UUID WRITE = UUID.fromString("6e400002-b5a3-f393-e0a9-e50e24dcca9e");
    private static final UUID NOTIFY = UUID.fromString("6e400003-b5a3-f393-e0a9-e50e24dcca9e");
    private static final UUID CCCD = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb");
    private static final Handler main = new Handler(Looper.getMainLooper());
    static String status = Lang.text("아직 반지에 다시 연결하지 않았습니다.","Ring has not been reconnected yet.");
    private static RingBle active;
    static boolean busy() { return active != null; }
    private final Consumer<String> listener;
    private final Context context;
    private static final byte STABLE_PROFILE = 1;
    private BluetoothGatt gatt;
    private BluetoothGattCharacteristic write;
    private int step;
    private boolean done;
    private final Runnable timeout = () -> finish(Lang.text("BLE 응답 시간 초과: QRing 종료 및 재연결 필요","BLE timeout: close QRing and reconnect"));
    private RingBle(Context context, Consumer<String> listener) { this.context=context.getApplicationContext(); this.listener=listener; }
    private boolean permitted() { return Build.VERSION.SDK_INT < 31 || context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)==PackageManager.PERMISSION_GRANTED; }
    @SuppressLint("MissingPermission") // Runtime permission checked above before accessing Bluetooth.
    static void reconnect(Context context, Consumer<String> listener) {
        if (active != null) active.finish(Lang.text("이전 요청 종료","Previous request ended"));
        RingBle op = new RingBle(context,listener);
        active=op;
        if (!op.permitted()) { op.finish(Lang.text("주변 기기 권한을 허용하세요","Allow Nearby devices")); return; }
        try {
            BluetoothAdapter adapter=context.getSystemService(BluetoothManager.class).getAdapter();
            if (adapter==null || !adapter.isEnabled()) { op.finish(Lang.text("블루투스를 켜세요","Turn on Bluetooth")); return; }
            List<BluetoothDevice> rings=new ArrayList<>();
            for (BluetoothDevice device:adapter.getBondedDevices()) {
                String name=device.getName();
                if (name!=null && name.toUpperCase(Locale.ROOT).contains("R08")) rings.add(device);
            }
            if (rings.size()!=1) { op.finish(Lang.text("R08 한 개만 블루투스 등록 후 다시 시도하세요","Pair exactly one R08 and retry")); return; }
            op.report(Lang.text("R08 BLE 연결 중...","Connecting R08 BLE..."));
            op.gatt=rings.get(0).connectGatt(context.getApplicationContext(),false,op.callback,BluetoothDevice.TRANSPORT_LE);
            if(op.gatt==null) { op.finish(Lang.text("GATT 연결 실패","GATT connection failed")); return; }
            main.postDelayed(op.timeout,25000);
        } catch(RuntimeException e) { op.finish(Lang.text("BLE 연결 오류: ","BLE connection error: ")+e.getMessage()); }
    }
    private void report(String message) { status=message; RingInput.note("BLE: " + message); listener.accept(message); }
    @SuppressLint("MissingPermission") // Cleanup is best effort if permission was revoked.
    private void finish(String message) {
        if(done)return; done=true; main.removeCallbacks(timeout);
        if(gatt!=null) { try {gatt.disconnect();gatt.close();} catch(RuntimeException ignored){} gatt=null; }
        if(active==this)active=null; report(message);
    }
    @SuppressLint("MissingPermission") // Every posted GATT operation checks permission and handles revocation.
    private final BluetoothGattCallback callback=new BluetoothGattCallback(){
        @Override public void onConnectionStateChange(BluetoothGatt g,int status,int state){
            main.post(()->{if(done)return; if(!permitted()){finish(Lang.text("블루투스 권한이 취소되었습니다","Bluetooth permission revoked"));return;} try { if(status!=BluetoothGatt.GATT_SUCCESS || state==BluetoothProfile.STATE_DISCONNECTED){finish(Lang.text("BLE 연결 끊김: ","BLE disconnected: ")+status);return;} if(state==BluetoothProfile.STATE_CONNECTED && !g.discoverServices())finish(Lang.text("서비스 탐색 실패","Service discovery failed")); } catch(SecurityException e){finish(Lang.text("블루투스 권한 오류","Bluetooth permission error"));}});
        }
        @Override public void onServicesDiscovered(BluetoothGatt g,int status){
            main.post(()->{if(done)return; if(!permitted()){finish(Lang.text("블루투스 권한이 취소되었습니다","Bluetooth permission revoked"));return;} try { BluetoothGattService svc=g.getService(SERVICE); if(status!=0||svc==null){finish(Lang.text("R08 제어 서비스 없음","R08 control service missing"));return;} write=svc.getCharacteristic(WRITE); BluetoothGattCharacteristic notify=svc.getCharacteristic(NOTIFY); if(write==null||notify==null){finish(Lang.text("R08 제어 특성 없음","R08 control characteristic missing"));return;} BluetoothGattDescriptor descriptor=notify.getDescriptor(CCCD); if(descriptor==null||!g.setCharacteristicNotification(notify,true)){finish(Lang.text("BLE 알림 설정 실패","BLE notification setup failed"));return;} descriptor.setValue(BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE); if(!g.writeDescriptor(descriptor))finish(Lang.text("BLE 알림 등록 실패","BLE notification registration failed")); } catch(SecurityException e){finish(Lang.text("블루투스 권한 오류","Bluetooth permission error"));}});
        }
        @Override public void onDescriptorWrite(BluetoothGatt g,BluetoothGattDescriptor d,int status){main.post(()->{if(done)return;if(status!=0)finish(Lang.text("BLE 알림 등록 오류 ","BLE notification error ")+status);else send();});}
        @Override public void onCharacteristicWrite(BluetoothGatt g,BluetoothGattCharacteristic c,int status){main.post(()->{if(done)return;if(status!=0)finish(Lang.text("BLE 명령 전송 오류 ","BLE command error ")+status);});}
        @Override public void onCharacteristicChanged(BluetoothGatt g,BluetoothGattCharacteristic c){byte[] v=c.getValue(); if(v!=null){byte[] copy=v.clone();main.post(()->ack(copy));}}
    };
    private static String hex(byte[] data){StringBuilder s=new StringBuilder();for(byte b:data)s.append(String.format(java.util.Locale.ROOT,"%02x ",b&255));return s.toString().trim();}
    private void ack(byte[] data){
        if(done||data.length!=16||(data[0]&0x7f)!=0x3b)return;
        RingInput.note("BLE RX: "+hex(data));
        int sum=0;for(int i=0;i<15;i++)sum+=data[i]&255;
        if((sum&255)!=(data[15]&255))return;
        if((data[0]&128)!=0){finish(Lang.text("반지가 재연결 명령을 거부했습니다","Ring rejected the reconnect command"));return;}
        RingInput.note(Lang.text("BLE 명령 응답 ","BLE command response ") + (step+1) + "/3");
        step++; if(step==3)finish(Lang.text("반지 설정 완료. 진단에서 입력을 확인하세요.","Ring configured. Test input in diagnostics."));else main.postDelayed(()->{if(!done)send();},150);
    }
    @SuppressLint("MissingPermission") // Runtime permission checked immediately before write.
    private void send(){
        if(done)return;
        if(!permitted()){finish(Lang.text("블루투스 권한이 취소되었습니다","Bluetooth permission revoked"));return;}
        try {
        byte[] frame=new byte[16];frame[0]=0x3b;frame[1]=2;frame[2]=(byte)step;
        if(step==0){frame[3]=STABLE_PROFILE;frame[4]=5;}else if(step==2){frame[3]=STABLE_PROFILE;frame[4]=1;}
        int sum=0;for(int i=0;i<15;i++)sum+=frame[i]&255;frame[15]=(byte)sum;
        int props=write.getProperties();
        write.setWriteType((props&BluetoothGattCharacteristic.PROPERTY_WRITE)!=0?BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT:BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE);
        write.setValue(frame);if(!gatt.writeCharacteristic(write))finish(Lang.text("BLE 명령 전송 실패","BLE command write failed"));
        } catch(SecurityException e){finish(Lang.text("블루투스 권한 오류","Bluetooth permission error"));}
    }
}
