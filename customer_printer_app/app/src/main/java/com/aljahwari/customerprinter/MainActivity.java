package com.aljahwari.customerprinter;

import android.Manifest;
import android.app.Activity;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothSocket;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.widget.*;

import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.*;

public class MainActivity extends Activity {
    private final UUID SPP_UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");
    private EditText nameInput, phoneInput, serialInput;
    private Spinner printerSpinner;
    private TextView statusText;
    private final List<BluetoothDevice> devices = new ArrayList<>();
    private BluetoothAdapter bluetoothAdapter;

    @Override public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        nameInput = findViewById(R.id.nameInput);
        phoneInput = findViewById(R.id.phoneInput);
        serialInput = findViewById(R.id.serialInput);
        printerSpinner = findViewById(R.id.printerSpinner);
        statusText = findViewById(R.id.statusText);
        bluetoothAdapter = BluetoothAdapter.getDefaultAdapter();
        findViewById(R.id.refreshButton).setOnClickListener(v -> loadPairedDevices());
        findViewById(R.id.printButton).setOnClickListener(v -> validateAndPrint());
        requestBluetoothPermission();
    }

    private void requestBluetoothPermission() {
        if (Build.VERSION.SDK_INT >= 31 && checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT}, 50);
        } else loadPairedDevices();
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == 50 && grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) loadPairedDevices();
        else statusText.setText("يلزم السماح بالبلوتوث حتى يتم الاتصال بالطابعة.");
    }

    private void loadPairedDevices() {
        if (bluetoothAdapter == null) { statusText.setText("هذا الهاتف لا يدعم البلوتوث."); return; }
        if (!bluetoothAdapter.isEnabled()) { statusText.setText("شغّل البلوتوث ثم اضغط تحديث."); return; }
        if (Build.VERSION.SDK_INT >= 31 && checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) return;
        devices.clear();
        devices.addAll(bluetoothAdapter.getBondedDevices());
        List<String> names = new ArrayList<>();
        for (BluetoothDevice d : devices) names.add((d.getName() == null ? "طابعة" : d.getName()) + "\n" + d.getAddress());
        if (names.isEmpty()) names.add("لا توجد أجهزة مقترنة");
        printerSpinner.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, names));
        statusText.setText(devices.isEmpty() ? "اقرن طابعة PT-210 من إعدادات البلوتوث أولاً." : "اختر الطابعة ثم أدخل البيانات.");
    }

    private void validateAndPrint() {
        String name = nameInput.getText().toString().trim();
        String phone = phoneInput.getText().toString().trim();
        String serial = serialInput.getText().toString().trim();
        if (name.isEmpty() || phone.isEmpty() || serial.isEmpty()) {
            Toast.makeText(this, "أدخل الاسم والرقم والرقم التسلسلي", Toast.LENGTH_SHORT).show(); return;
        }
        if (devices.isEmpty() || printerSpinner.getSelectedItemPosition() >= devices.size()) {
            Toast.makeText(this, "اختر طابعة مقترنة", Toast.LENGTH_SHORT).show(); return;
        }
        BluetoothDevice device = devices.get(printerSpinner.getSelectedItemPosition());
        statusText.setText("جارٍ الاتصال والطباعة...");
        new Thread(() -> printReceipt(device, name, phone, serial)).start();
    }

    private void printReceipt(BluetoothDevice device, String name, String phone, String serial) {
        BluetoothSocket socket = null;
        try {
            if (Build.VERSION.SDK_INT >= 31 && checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) throw new SecurityException();
            socket = device.createRfcommSocketToServiceRecord(SPP_UUID);
            bluetoothAdapter.cancelDiscovery();
            socket.connect();
            OutputStream out = socket.getOutputStream();
            out.write(new byte[]{0x1B, 0x40});
            Bitmap bitmap = makeReceiptBitmap(name, phone, serial);
            out.write(bitmapToEscPos(bitmap));
            out.write(new byte[]{0x0A,0x0A,0x0A});
            out.flush();
            runOnUiThread(() -> {
                statusText.setText("تمت الطباعة بنجاح");
                nameInput.setText(""); phoneInput.setText(""); serialInput.setText("");
            });
        } catch (Exception e) {
            runOnUiThread(() -> statusText.setText("تعذر الطباعة: تأكد من تشغيل الطابعة واختيارها بشكل صحيح."));
        } finally {
            try { if (socket != null) socket.close(); } catch (Exception ignored) {}
        }
    }

    private Bitmap makeReceiptBitmap(String name, String phone, String serial) {
        int width = 384, height = 360;
        Bitmap bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp); c.drawColor(Color.WHITE);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG); p.setColor(Color.BLACK); p.setTextAlign(Paint.Align.CENTER);
        p.setTypeface(android.graphics.Typeface.create("sans", android.graphics.Typeface.BOLD)); p.setTextSize(30);
        c.drawText("بيانات العميل", width/2f, 45, p);
        p.setStrokeWidth(2); c.drawLine(20, 62, width-20, 62, p);
        p.setTypeface(android.graphics.Typeface.create("sans", android.graphics.Typeface.NORMAL)); p.setTextSize(24);
        c.drawText("اسم العميل: " + name, width/2f, 110, p);
        c.drawText("رقم الهاتف: " + phone, width/2f, 160, p);
        c.drawText("الرقم التسلسلي: " + serial, width/2f, 210, p);
        p.setTextSize(20);
        String date = new SimpleDateFormat("yyyy/MM/dd  HH:mm", Locale.getDefault()).format(new Date());
        c.drawText(date, width/2f, 265, p);
        c.drawLine(20, 288, width-20, 288, p);
        p.setTypeface(android.graphics.Typeface.create("sans", android.graphics.Typeface.BOLD));
        c.drawText("الجهوري للكمبيوتر وتقنية المعلومات", width/2f, 330, p);
        return bmp;
    }

    private byte[] bitmapToEscPos(Bitmap bitmap) throws Exception {
        int width = bitmap.getWidth();
        int height = bitmap.getHeight();
        int bytesPerLine = (width + 7) / 8;
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(new byte[]{0x1D, 0x76, 0x30, 0x00, (byte)(bytesPerLine & 0xFF), (byte)((bytesPerLine >> 8) & 0xFF), (byte)(height & 0xFF), (byte)((height >> 8) & 0xFF)});
        for (int y = 0; y < height; y++) {
            for (int xByte = 0; xByte < bytesPerLine; xByte++) {
                int value = 0;
                for (int bit = 0; bit < 8; bit++) {
                    int x = xByte * 8 + bit;
                    if (x < width) {
                        int pixel = bitmap.getPixel(x, y);
                        int gray = (Color.red(pixel) + Color.green(pixel) + Color.blue(pixel)) / 3;
                        if (gray < 160) value |= (1 << (7 - bit));
                    }
                }
                out.write(value);
            }
        }
        return out.toByteArray();
    }
}
