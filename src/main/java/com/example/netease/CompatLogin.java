package com.example.netease;

import com.example.netease.core.*;
import com.example.netease.net.*;
import com.example.netease.svc.*;
import com.example.netease.ui.LatestTask;
import com.example.netease.ui.controller.LoginController;
import java.awt.*;
import java.awt.event.*;
import java.util.function.Consumer;
import javax.swing.*;

/** Independent of the host's obfuscated Compose components. All UI state lives on the EDT. */
final class CompatLogin implements LoginController.Ports, LoginController.Async {
    private static CompatLogin active;
    private static volatile boolean stopped;
    private final LatestTask tasks = new LatestTask("netease-login-compat");
    private final JDialog dialog = new JDialog((Frame)null,"网易云音乐 · 登录",false);
    private final JLabel image = new JLabel("",SwingConstants.CENTER);
    private final JTextArea message = new JTextArea(3,28);
    private final JTextField phone = new JTextField(14);
    private final JPasswordField code = new JPasswordField(14);
    private final JButton send = new JButton("发送验证码"), submit = new JButton("登录"), refresh = new JButton("刷新二维码");
    private final JTabbedPane tabs = new JTabbedPane();
    private final LoginController controller = new LoginController(this,this,s -> SwingUtilities.invokeLater(()->render(s)));
    private final Timer timer = new Timer(1000,e -> controller.tick());
    private String lastKey="";
    static void start(){stopped=false;}
    static void stop(){
        stopped=true;
        SwingUtilities.invokeLater(()->{if(active!=null)active.finish();});
    }
    static void info(String title,String text){
        SwingUtilities.invokeLater(()->{
            if(stopped)return;
            JTextArea body=new JTextArea(text,5,30);
            body.setEditable(false);body.setLineWrap(true);body.setWrapStyleWord(true);
            body.setOpaque(false);
            JOptionPane.showMessageDialog(KeyboardFocusManager.getCurrentKeyboardFocusManager().getActiveWindow(),body,title,JOptionPane.INFORMATION_MESSAGE);
        });
    }
    static void updates(){
        PluginUpdater u=PluginUpdater.global();
        if(u==null){info("检查更新","更新服务未启动");return;}
        u.checkManually().whenComplete((result,error)->{
            if(error!=null||result==null){info("检查更新","检查失败，请检查网络连接");return;}
            String msg=result.error();
            if(msg==null||msg.isBlank()){
                var state=result.state();
                msg=state==null?"未获得版本信息":state.message();
                if(state!=null && state.release()!=null)msg="上游版本 "+state.release().version()+"\n"+msg;
            }
            info("检查更新",msg+"\n上游原版不包含本地兼容修复。");
        });
    }
    static void show(){
        SwingUtilities.invokeLater(()->{
            if(stopped)return;
            if(active!=null){active.dialog.toFront();return;}
            try{
                active=new CompatLogin();
                active.dialog.setVisible(true);
                active.controller.open();
                active.timer.start();
                PluginLog.i("compat","登录窗口已打开");
            }catch(Throwable ex){
                if(active!=null)active.finish();
                PluginLog.e("compat","登录窗口创建失败",ex);
                info("登录","无法打开登录窗口 "+ex.getClass().getSimpleName());
            }
        });
    }
    private CompatLogin(){
        JPanel qr=new JPanel(new BorderLayout());
        qr.add(image);qr.add(refresh,BorderLayout.SOUTH);
        JPanel sms=new JPanel(new GridBagLayout());
        GridBagConstraints g=new GridBagConstraints();
        g.insets=new Insets(8,4,8,4);
        g.gridy=0;sms.add(new JLabel("手机号"),g);sms.add(phone,g);
        g.gridy=1;sms.add(new JLabel("验证码"),g);sms.add(code,g);
        g.gridy=2;sms.add(send,g);sms.add(submit,g);
        tabs.addTab("扫码登录",qr);tabs.addTab("短信登录",sms);
        tabs.addChangeListener(e->controller.switchTo(tabs.getSelectedIndex()==0?LoginController.Mode.QR:LoginController.Mode.SMS));
        send.addActionListener(e->controller.sendCode(phone.getText().trim()));
        submit.addActionListener(e->controller.submitCode(phone.getText().trim(),new String(code.getPassword()).trim()));
        refresh.addActionListener(e->controller.refreshQr());
        message.setEditable(false);message.setLineWrap(true);message.setOpaque(false);
        JPanel root=new JPanel(new BorderLayout(0,12));
        root.setBorder(BorderFactory.createEmptyBorder(16,16,12,16));
        root.add(tabs);root.add(message,BorderLayout.SOUTH);
        dialog.setContentPane(root);
        dialog.setSize(430,510);
        dialog.setMinimumSize(new Dimension(380,460));
        dialog.setLocationRelativeTo(KeyboardFocusManager.getCurrentKeyboardFocusManager().getActiveWindow());
        dialog.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        dialog.addWindowListener(new WindowAdapter(){public void windowClosing(WindowEvent e){finish();}});
    }
    private void finish(){
        if(active!=this)return;
        active=null;timer.stop();controller.close();tasks.close();
        code.setText("");phone.setText("");image.setIcon(null);dialog.dispose();
    }
    private void render(LoginController.State s){
        if(active!=this)return;
        if(s.phase()==LoginController.Phase.LOGGED_IN){finish();info("登录成功",AccountService.statusLine());return;}
        message.setText(s.mode()==LoginController.Mode.RISK?"网易云要求额外行为验证。兼容窗口暂不支持，请切换登录方式。":s.message());
        send.setEnabled(!s.busy()&&s.cooldownLeft()==0);
        send.setText(s.cooldownLeft()>0?s.cooldownLeft()+" 秒":"发送验证码");
        submit.setEnabled(!s.busy());refresh.setEnabled(!s.busy());
        if(s.qrExpired()||s.qrPng()==null||s.mode()!=LoginController.Mode.QR){
            image.setIcon(null);lastKey="";
        }else if(image.getIcon()==null||!lastKey.equals(s.qrKey())){
            lastKey=s.qrKey();
            ImageIcon icon=new ImageIcon(s.qrPng());
            if(icon.getIconWidth()>300)icon=new ImageIcon(icon.getImage().getScaledInstance(280,280,Image.SCALE_REPLICATE));
            image.setIcon(icon);
        }
    }
    public boolean startQr(boolean force){return AccountService.startQr(force);}
    public AccountService.LoginStatus status(){return AccountService.status();}
    public Dto.QrSession qrImage(){return AccountService.qrImage();}
    public boolean qrRiskRequired(){return AccountService.qrRiskRequired();}
    public String qrVerifyUrl(){return AccountService.qrVerifyUrl();}
    public void retryQrAfterRisk(){AccountService.retryQrAfterRisk();}
    public boolean pauseQrWatch(){return AccountService.pauseQrWatch();}
    public boolean wasLoggedInAtOpen(){return AccountService.wasLoggedInAtOpen();}
    public Dto.SmsResult sendCode(String phone,String source){return SmsLogin.sendCodeNow(phone,source);}
    public NeteaseApi.LoginOutcome loginSms(String phone,String code,String source){return SmsLogin.loginNow(phone,code,source);}
    public void openVerify(String url,boolean fromQr,Runnable retry){}
    public void closeVerify(){}
    public String maskPhone(String p){return p.length()==11?p.substring(0,3)+"****"+p.substring(7):"***";}
    public long nowMs(){return System.currentTimeMillis();}
    public <T> void run(LoginController.Fetcher<T> work,Consumer<T> success,Consumer<Throwable> failure){tasks.run(work::fetch,success,failure);}
    public void cancel(){tasks.cancelCurrent();}
    public void close(){tasks.close();}
}
