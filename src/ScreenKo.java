import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.*;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.*;
import static java.nio.charset.StandardCharsets.UTF_8;

public final class ScreenKo {
    static final Color INK = new Color(24,40,66), MUTED = new Color(80,100,124),
            TEAL = new Color(0,112,99), PAPER = new Color(239,244,247);
    static final String[] CODES = {"eng","jpn","chi_sim","chi_tra"};
    static final Path HOME = Path.of(System.getProperty("jpackage.app-path",
            Path.of("ScreenKo.exe").toAbsolutePath().toString())).getParent();
    final JFrame frame = new JFrame("ScreenKo  ·  화면 번역");
    final JLabel area = label("번역할 화면을 드래그로 선택하세요",14,MUTED);
    final JLabel state = label("대기 중",14,TEAL);
    final JTextArea original = field(15), translated = field(23);
    final JComboBox<String> language = new JComboBox<>(new String[]{"영어","일본어","중국어 간체","중국어 번체"});
    final JSpinner seconds = new JSpinner(new SpinnerNumberModel(5,1,60,1));
    static final String[] LEVELS = {"자동","최저","보통","최고"};
    static final String[] PROFILES = {"auto","low","normal","high"};
    final JComboBox<String> quality = new JComboBox<>(LEVELS);
    enum Resource {
        STANDARD("기존 방식"), ECO("자원 절약"), CPU("메모리 우선 · CPU");
        final String label;
        Resource(String label){this.label=label;}
        public String toString(){return label;}
    }
    final JComboBox<Resource> resources=new JComboBox<>(Resource.values());
    Resource resource(){return (Resource)resources.getSelectedItem();}
    final JLabel gpu = label("GPU 확인 중…",13,MUTED);
    Device device;
    boolean running;
    final JButton start = button("번역 시작",TEAL);
    final ExecutorService worker = Executors.newSingleThreadExecutor(Thread.ofPlatform().daemon().factory());
    final javax.swing.Timer timer = new javax.swing.Timer(5000, e -> capture());
    final Engine engine = new Engine();
    Rectangle region;
    volatile int epoch;
    boolean busy;
    BufferedImage previous;
    static boolean identical(BufferedImage a, BufferedImage b) {
        if (a==null || b==null || a.getWidth()!=b.getWidth() || a.getHeight()!=b.getHeight()) return false;
        if (a.getType()==b.getType() && a.getType()==BufferedImage.TYPE_INT_RGB
                && a.getRaster().getDataBuffer() instanceof java.awt.image.DataBufferInt x
                && b.getRaster().getDataBuffer() instanceof java.awt.image.DataBufferInt y
                && x.getSize()==a.getWidth()*a.getHeight() && y.getSize()==x.getSize())
            return Arrays.equals(x.getData(),y.getData());
        int w=a.getWidth();
        int[] x=new int[w], y=new int[w];
        for(int row=0;row<a.getHeight();row++) {
            a.getRGB(0,row,w,1,x,0,w); b.getRGB(0,row,w,1,y,0,w);
            if(!Arrays.equals(x,y)) return false;
        }
        return true;
    }
    static byte[] png(BufferedImage image) throws IOException {
        var bytes = new ByteArrayOutputStream();
        ImageIO.write(image,"png",bytes);
        return bytes.toByteArray();
    }


    record Device(String name, int level) {}
    static Device selectDevice(String output) {
        Device best = new Device("Vulkan GPU 미감지",1);
        var matcher = java.util.regex.Pattern.compile(
                "(?m)^\\s*Vulkan\\d+:\\s*(.+?)\\s*\\((\\d+) MiB,\\s*(\\d+) MiB free\\)").matcher(output);
        while (matcher.find()) {
            String name = matcher.group(1);
            int available = Integer.parseInt(matcher.group(3));
            boolean discrete = name.matches("(?i).*(GeForce|Quadro|RTX|Radeon.*RX\\s*\\d{4}(?!\\d)|Arc.*[AB]\\d{3}).*");
            int level = available < 4096 ? 1 : discrete && available >= 8192 ? 3 : 2;
            if (level > best.level() || best.name().equals("Vulkan GPU 미감지"))
                best = new Device(name,level);
        }
        return best;
    }
    static Device detectDevice() {
        if ("0".equals(System.getenv("SCREENKO_LAYERS"))) return new Device("CPU 전용 설정",1);
        try {
            Process check = new ProcessBuilder(HOME.resolve("engine/llama/llama-server.exe").toString(),
                    "--list-devices").redirectErrorStream(true).start();
            if (check.waitFor(10,TimeUnit.SECONDS))
                return selectDevice(new String(check.getInputStream().readAllBytes(),UTF_8));
            check.destroyForcibly();
        } catch (IOException ignored) {
            // A CPU-only installation can still run the lightweight engine.
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
        return new Device("GPU 확인 실패",1);
    }
    int selectedLevel() {
        return quality.getSelectedIndex() == 0 ? device.level() : quality.getSelectedIndex();
    }
    void showProfile() {
        if (device == null) return;
        int level = selectedLevel();
        String detail = switch (level) {
            case 1 -> "경량 번역 · CPU";
            case 2 -> "TranslateGemma 4B";
            default -> "TranslateGemma 4B · OCR 2회";
        };
        gpu.setText(device.name()+"   /   "+LEVELS[level]+" · "+detail);
        gpu.setToolTipText(gpu.getText());
        updateStrategy();
    }
    TranslationContext.Mode selectedStrategy(){
        return device==null || selectedLevel()==1 ? TranslationContext.Mode.BASIC :
                (TranslationContext.Mode)strategy.getSelectedItem();
    }
    void updateStrategy(){
        boolean available=device!=null && selectedLevel()!=1;
        strategy.setEnabled(available && !busy && !editing);
        resetContext.setEnabled(available && !busy);
        strategyHint.setText(device==null ? "성능 확인 중…" : available ? selectedStrategy().hint :
                "최저 성능은 기본 번역만 지원합니다. 보통 이상에서 변경할 수 있습니다.");
    }
    void clearContext(){
        retryLayout=null;
        context.clear();
        previousLayout=null;
        previous=null;
    }
    void strategyChanged(){
        updateStrategy();
        save();
        if(strategy.isEnabled() && retryLayout!=null && !editing && !picking
                && Files.isRegularFile(HOME.resolve("engine/ready"))){
            timer.stop();
            submit(retryLayout);
        }
    }
    void sourceFont() {
        if(history.live()) sourceFont(language.getSelectedIndex());
    }
    void sourceFont(int index){
        String family = switch(index){
            case 1 -> "Yu Gothic";
            case 2 -> "Microsoft YaHei";
            case 3 -> "Microsoft JhengHei";
            default -> "Segoe UI";
        };
        original.setFont(new Font(family, Font.PLAIN, 17));
    }

    static Font font(int size) { return new Font("Malgun Gothic",Font.PLAIN,size); }
    static JLabel label(String text,int size, Color color) {
        JLabel l = new JLabel(text);
        l.setFont(font(size).deriveFont(Font.BOLD));
        l.setForeground(color);
        return l;
    }
    static JButton button(String text,Color bg) {
        JButton b = new JButton(text);
        b.setForeground(Color.WHITE);
        b.setBackground(bg);
        b.setBorder(new EmptyBorder(9,17,9,17));
        b.setFocusPainted(false);
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return b;
    }
    static JTextArea field(int size) {
        JTextArea t = new JTextArea();
        t.setFont(font(size));
        t.setForeground(INK);
        t.setLineWrap(true);
        t.setWrapStyleWord(true);
        t.setEditable(false);
        return t;
    }
    static JPanel box(Color bg) {
        JPanel p = new JPanel(new BorderLayout(12,10));
        p.setBackground(bg);
        p.setBorder(new EmptyBorder(15,18,15,18));
        return p;
    }
    static JPanel row(Component... elements) {
        JPanel p = new JPanel(new FlowLayout(FlowLayout.LEFT,9,0));
        p.setOpaque(false);
        for (Component c : elements) p.add(c);
        return p;
    }
    static JScrollPane scroll(JTextArea t) {
        JScrollPane s = new JScrollPane(t);
        s.setBorder(null);
        return s;
    }
    final JComboBox<String> mode=new JComboBox<>(new String[]{"편집","잠금","숨김"});
    final JSlider opacity=new JSlider(35,100,95);
    final JSpinner size=new JSpinner(new SpinnerNumberModel(23,12,64,1));
    final JCheckBox compact=new JCheckBox("글자만 보기");
    final JCheckBox pass=new JCheckBox("클릭 통과");
    final TranslationHistory history=new TranslationHistory();
    final TranslationContext context=new TranslationContext();
    final JComboBox<TranslationContext.Mode> strategy=new JComboBox<>(TranslationContext.Mode.values());
    final JButton resetContext=button("문맥 초기화",MUTED);
    final JLabel strategyHint=label(TranslationContext.Mode.DIALOGUE.hint,12,MUTED);
    String previewSource;
    StringBuilder preview;
    boolean areaChanged;
    final TextWindow output=new TextWindow(this,true,translated);
    final TextWindow source=new TextWindow(this,false,original);
    final CaptureFrame outline=new CaptureFrame(this);
    final javax.swing.Timer idle=new javax.swing.Timer(45000,e->release());
    final Properties prefs=new Properties();
    final Path settings=HOME.resolve("screenko.properties");
    DesktopTray tray;
    boolean picking,editing,loaded;
    final JButton pick=button("영역 선택",INK);

    JPanel card(Component title,Component... rows) {
        JPanel panel=box(Color.WHITE);
        panel.setBorder(new EmptyBorder(9,18,9,18));
        panel.add(title,BorderLayout.NORTH);
        JPanel body=new JPanel(new GridLayout(0,1,0,6));
        body.setOpaque(false);
        for(Component c:rows) body.add(c);
        panel.add(body);
        return panel;
    }
    ScreenKo() {
        timer.setRepeats(false);
        idle.setRepeats(false);
        frame.setTitle("ScreenKo · 설정");
        for(JFrame w:new JFrame[]{frame,output.frame,source.frame}) w.setIconImage(DesktopTray.logo(false));
        frame.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        frame.setLocationRelativeTo(null);
        JPanel root=box(PAPER);
        JPanel heading=box(INK);
        heading.add(label("ScreenKo",23,Color.WHITE),BorderLayout.WEST);
        heading.add(label("화면 번역 설정",14,new Color(184,209,220)));
        heading.add(start,BorderLayout.EAST);
        root.add(heading,BorderLayout.NORTH);
        JPanel stack=new JPanel();
        stack.setOpaque(false);
        stack.setLayout(new BoxLayout(stack,BoxLayout.Y_AXIS));
        stack.add(card(label("캡처 영역",15,TEAL),row(pick,area),row(label("테두리",13,MUTED),mode,
                label("빨간 선은 이동 · 흰 점은 크기 조절",12,MUTED))));
        stack.add(Box.createVerticalStrut(9));
        var header=new JPanel(new BorderLayout());
        header.setOpaque(false);
        header.add(label("번역",15,TEAL),BorderLayout.WEST);
        resources.setSelectedItem(Resource.ECO);
        resources.setToolTipText("선택한 모델 유지 · 절약은 연산량을 나눠 처리하고, 메모리 우선은 CPU만 사용해 더 느릴 수 있습니다.");
        header.add(resources,BorderLayout.EAST);
        resetContext.setBorder(new EmptyBorder(4,12,4,12));
        stack.add(card(header,row(label("원문",13,MUTED),language,label("주기",13,MUTED),seconds,
                label("초",13,MUTED),label("성능",13,MUTED),quality),row(gpu),
                row(label("번역 방식",13,MUTED),strategy,resetContext),row(strategyHint)));
        stack.add(Box.createVerticalStrut(9));
        opacity.setPreferredSize(new Dimension(115,26));
        JLabel alpha=label("95%",13,MUTED);
        alpha.setPreferredSize(new Dimension(48,25));
        for(var b:new JComponent[]{opacity,pass,compact,output.visible,output.pinned,source.visible,source.pinned})
            b.setOpaque(false);
        stack.add(card(label("결과 창",15,TEAL),row(output.visible,output.pinned,compact,pass),
                row(label("글자 크기",13,MUTED),size,label("불투명도",13,MUTED),opacity,alpha),
                row(source.visible,source.pinned)));
        root.add(stack);
        var bottom=new JPanel(new BorderLayout(6,6));
        bottom.setOpaque(false);
        bottom.add(state);
        var quit=button("종료",MUTED);
        quit.addActionListener(e->quit());
        bottom.add(quit,BorderLayout.EAST);
        root.add(bottom,BorderLayout.SOUTH);
        frame.setContentPane(root);
        frame.pack();
        updateStrategy();
        frame.setMinimumSize(new Dimension(Math.max(555,frame.getWidth()),frame.getHeight()));
        frame.setSize(frame.getMinimumSize());
        frame.setLocationRelativeTo(null);
        output.frame.setLocation(frame.getX()+frame.getWidth()+12,frame.getY());
        source.frame.setLocation(output.frame.getX(),frame.getY()+245);
        readSettings();
        updateIdleDelay();
        seconds.addChangeListener(e->updateIdleDelay());
        resources.addActionListener(e->updateIdleDelay());
        sourceFont();
        output.apply();source.apply();
        alpha.setText(opacity.getValue()+"%");
        pass.setEnabled(WinClick.available);
        state.addPropertyChangeListener("text",e->{
            state.setToolTipText(state.getText());
            if(tray!=null && tray.installed()) tray.icon.setToolTip("ScreenKo · "+state.getText());
        });
        quality.addActionListener(e->showProfile());
        language.addActionListener(e->clearContext());
        strategy.addActionListener(e->strategyChanged());
        resetContext.addActionListener(e->{
            context.clear();
            state.setText("문맥 초기화 완료 · 이전 번역 이력은 유지됩니다.");
        });
        mode.addActionListener(e->{outline.refresh();syncTray();});
        compact.addActionListener(e->output.apply());
        pass.addActionListener(e->{output.apply();syncTray();});
        size.addChangeListener(e->output.apply());
        opacity.addChangeListener(e->{alpha.setText(opacity.getValue()+"%");output.apply();});
        pick.addActionListener(e->choose());
        start.addActionListener(e->toggle());
        frame.addWindowListener(new java.awt.event.WindowAdapter(){
            public void windowClosing(java.awt.event.WindowEvent e){
                if(tray!=null && tray.installed()){save();frame.setVisible(false);}
                else quit();
            }
            public void windowIconified(java.awt.event.WindowEvent e){
                if(tray!=null && tray.installed()){save();frame.setVisible(false);}
            }
        });
        if (Files.exists(HOME.resolve("engine/ready"))) {
            start.setEnabled(false);
            CompletableFuture.supplyAsync(ScreenKo::detectDevice).thenAcceptAsync(found -> {
                device=found;showProfile();start.setEnabled(true);syncTray();
            },SwingUtilities::invokeLater);
        } else {
            device=new Device("설치 후 자동 감지",1);
            showProfile();
            state.setText("설치 파일을 다시 실행해 엔진을 설치하세요.");
        }
        Runtime.getRuntime().addShutdownHook(new Thread(engine::close));
    }
    void open() {
        loaded=true;
        tray=new DesktopTray(this);
        if(!tray.installed()) state.setText("트레이를 사용할 수 없어 설정 창을 유지합니다.");
        showSettings();
        if(output.visible.isSelected()) output.display(true);
        if(source.visible.isSelected()) source.display(true);
        syncTray();
    }
    void syncTray(){if(tray!=null) tray.sync();}
    void showSettings(){
        if(picking) return;
        frame.setState(Frame.NORMAL);
        avoidOverlap(frame);
        frame.setVisible(true);
        frame.toFront();
    }
    void quit(){
        save();
        if(tray!=null) tray.remove();
        engine.close();
        System.exit(0);
    }
    void readSettings(){
        if(!Files.isRegularFile(settings)) return;
        try(var in=Files.newInputStream(settings)){
            prefs.load(in);
            language.setSelectedIndex(Integer.parseInt(prefs.getProperty("lang","0")));
            quality.setSelectedIndex(Integer.parseInt(prefs.getProperty("quality","0")));
            resources.setSelectedItem(Resource.valueOf(prefs.getProperty("resource","ECO")));
            strategy.setSelectedItem(TranslationContext.Mode.valueOf(prefs.getProperty("strategy","BASIC")));
            mode.setSelectedIndex(Integer.parseInt(prefs.getProperty("mode","0")));
            seconds.setValue(Math.clamp(Integer.parseInt(prefs.getProperty("seconds","5")),1,60));
            size.setValue(Math.clamp(Integer.parseInt(prefs.getProperty("size","23")),12,64));
            opacity.setValue(Integer.parseInt(prefs.getProperty("opacity","95")));
            compact.setSelected(Boolean.parseBoolean(prefs.getProperty("compact")));
            for(var w:new TextWindow[]{output,source}){
                String id=w.output?"output":"source";
                w.visible.setSelected(Boolean.parseBoolean(prefs.getProperty(id+"Show",String.valueOf(w.output))));
                w.pinned.setSelected(Boolean.parseBoolean(prefs.getProperty(id+"Pin",String.valueOf(w.output))));
                restore(w.frame,id);
            }
            restore(frame,"settings");
        } catch(IOException|IllegalArgumentException ex){state.setText("일부 설정을 불러오지 못했습니다.");}
    }
    void restore(JFrame w,String id){
        String value=prefs.getProperty(id);
        if(value!=null){
            int[] p=Arrays.stream(value.split(",")).mapToInt(Integer::parseInt).toArray();
            if(p.length==4 && p[2]>0 && p[3]>0 && monitor(new Rectangle(p[0],p[1],p[2],p[3]))!=null)
                w.setBounds(p[0],p[1],p[2],p[3]);
        }
    }
    void save(){
        if(!loaded || picking) return;
        prefs.setProperty("lang",""+language.getSelectedIndex());
        prefs.setProperty("quality",""+quality.getSelectedIndex());
        prefs.setProperty("resource",resource().name());
        prefs.setProperty("strategy",((TranslationContext.Mode)strategy.getSelectedItem()).name());
        prefs.setProperty("mode",""+mode.getSelectedIndex());
        prefs.setProperty("seconds",""+seconds.getValue());
        prefs.setProperty("size",""+size.getValue());
        prefs.setProperty("opacity",""+opacity.getValue());
        prefs.setProperty("compact",""+compact.isSelected());
        for(var w:new TextWindow[]{output,source}){
            String id=w.output?"output":"source";
            prefs.setProperty(id+"Show",""+w.visible.isSelected());
            prefs.setProperty(id+"Pin",""+w.pinned.isSelected());
            remember(w.frame,id);
        }
        remember(frame,"settings");
        try(var out=Files.newOutputStream(settings)){prefs.store(out,"ScreenKo");}
        catch(IOException ex){state.setText("설정을 저장하지 못했습니다.");}
    }
    void remember(JFrame w,String id){
        Rectangle r=w.getBounds();
        if(w.getExtendedState()==Frame.NORMAL) prefs.setProperty(id,r.x+","+r.y+","+r.width+","+r.height);
    }
    void choose(){
        if(picking || editing) return;
        boolean resume=running, settingsOpen=frame.isVisible();
        if(resume) stop();
        picking=true;
        syncTray();
        outline.hide();
        frame.setVisible(false);
        output.frame.setVisible(false);
        source.frame.setVisible(false);
        try {
            Rectangle selected=RegionPicker.pick();
            if(selected!=null){
                region=selected;
                updateArea();
                state.setText("영역 선택 완료 · 번역을 시작하세요.");
            }
        } finally {
            picking=false;
            if(settingsOpen) showSettings();
            if(output.visible.isSelected()) output.display(true);
            if(source.visible.isSelected()) source.display(true);
            outline.refresh();
            syncTray();
        }
        if(resume && region!=null) toggle();
    }
    boolean pendingResult(){return preview!=null || areaChanged;}
    void refreshHistory(){
        output.refreshHistory();
        source.refreshHistory();
    }
    void displayPair(String input,String result,int lang){
        sourceFont(lang);
        if(original.getText().equals(input) && translated.getText().equals(result)) return;
        original.setText(input);
        translated.setText(result);
        original.setCaretPosition(0);
        translated.setCaretPosition(0);
    }
    void showCurrent(){
        var entry=history.current();
        if(history.live() && preview!=null) displayPair(previewSource,preview.toString(),language.getSelectedIndex());
        else if(history.live() && areaChanged) displayPair("","",language.getSelectedIndex());
        else if(entry!=null) displayPair(entry.source(),entry.translation(),entry.language());
        else if(history.live()) displayPair("","",language.getSelectedIndex());
        refreshHistory();
    }
    void navigate(int step){
        int target=history.position()+step;
        if(step<0 && history.live() && pendingResult()) target=history.size();
        if(step==0 || (step>0 && target>=history.size() && (!pendingResult() || target>history.size())))
            history.follow();
        else if(target>0 && target<=history.size()) history.select(target);
        else return;
        showCurrent();
    }
    void startPreview(String input,String prefix){
        previewSource=input;
        preview=new StringBuilder(prefix);
        showCurrent();
    }
    void appendPreview(String partial){
        if(preview==null) return;
        preview.append(partial);
        if(history.live()) translated.append(partial);
    }
    void discardPreview(){
        if(preview==null) return;
        preview=null;
        previewSource=null;
        showCurrent();
    }
    void finishReading(String input,String result){
        preview=null;
        previewSource=null;
        if(!input.isBlank() && !result.isBlank()){
            context.accept(input,result,millis());
            history.add(new TranslationHistory.Entry(input,result,language.getSelectedIndex()));
            areaChanged=false;
        }
        if(history.live()) showCurrent();
        else refreshHistory();
    }
    void updateArea(){
        clearContext();
        areaChanged=true;
        if(history.live()) showCurrent();
        else refreshHistory();
        area.setText(region.width+" × "+region.height+"     위치  "+region.x+", "+region.y);
    }
    void beginEdit(){
        editing=true;
        updateStrategy();
        epoch++;
        discardPreview();
        timer.stop();
        if(busy) engine.close();
        state.setText("영역 조절 중");
    }
    void endEdit(Rectangle selection){
        editing=false;
        updateStrategy();
        if(!selection.equals(region)){
            region=new Rectangle(selection);
            updateArea();
        }
        for(JFrame w:windows()) if(w.isVisible()) avoidOverlap(w);
        outline.refresh();
        if(running) capture(); else state.setText("영역 조절 완료");
    }
    void toggle(){
        if(running){stop();return;}
        if(device==null || picking || editing) return;
        if(!Files.exists(HOME.resolve("engine/ready"))){
            if(!Files.exists(HOME.resolve("Setup.cmd"))){
                JOptionPane.showMessageDialog(frame,"ScreenKo-Setup.exe를 다시 실행해 설치를 복구하세요.");
                return;
            }
            state.setText("같은 폴더에서 Setup.cmd를 실행하세요.");
            if(JOptionPane.showConfirmDialog(frame,"로컬 번역 엔진을 설치할까요? 인터넷과 Python 3.12가 필요합니다.",
                    "엔진 설치",JOptionPane.YES_NO_OPTION)==JOptionPane.YES_OPTION){
                try{
                    new ProcessBuilder("cmd.exe","/c","start","Setup.cmd").directory(HOME.toFile()).start();
                    quit();
                } catch(IOException ex){state.setText("Setup.cmd를 열 수 없습니다.");}
            }
            return;
        }
        if(region==null){choose();if(region==null)return;}
        language.setEnabled(false);quality.setEnabled(false);seconds.setEnabled(false);resources.setEnabled(false);
        sourceFont();
        running=true;
        previous=null;
        start.setText("일시 정지");
        timer.setDelay((int)seconds.getValue()*1000);
        if(!output.visible.isSelected()&&!source.visible.isSelected()) output.display(true);
        for(JFrame w:windows()) if(w.isVisible()) avoidOverlap(w);
        save();syncTray();
        capture();
    }
    JFrame[] windows(){return new JFrame[]{frame,output.frame,source.frame};}
    static GraphicsConfiguration monitor(Rectangle rect){
        for(var d:GraphicsEnvironment.getLocalGraphicsEnvironment().getScreenDevices()){
            var config=d.getDefaultConfiguration();
            if(config.getBounds().contains(rect)) return config;
        }
        return null;
    }
    boolean overlaps(JFrame w){
        return w.isShowing() && (w.getExtendedState()&Frame.ICONIFIED)==0 && region.intersects(w.getBounds());
    }
    void avoidOverlap(JFrame w) {
        if(region==null || !w.getBounds().intersects(region)) return;
        Rectangle best=null;
        int penalty=Integer.MAX_VALUE;
        for (var monitor:GraphicsEnvironment.getLocalGraphicsEnvironment().getScreenDevices()) {
            var config=monitor.getDefaultConfiguration();
            Rectangle usable=config.getBounds();
            Insets i=Toolkit.getDefaultToolkit().getScreenInsets(config);
            usable.setBounds(usable.x+i.left,usable.y+i.top,usable.width-i.left-i.right,usable.height-i.top-i.bottom);
            for(int x:new int[]{usable.x,usable.x+usable.width-w.getWidth()})
                for(int y:new int[]{usable.y,usable.y+usable.height-w.getHeight()}){
                    Rectangle candidate=new Rectangle(x,y,w.getWidth(),w.getHeight());
                    if(!usable.contains(candidate)||candidate.intersects(region))continue;
                    int cost=usable.intersects(region)?0:1;
                    for(JFrame other:windows()) if(other!=w && other.isShowing() && other.getBounds().intersects(candidate))cost+=3;
                    if(cost<penalty){best=candidate;penalty=cost;}
                }
        }
        if(best!=null)w.setLocation(best.x,best.y);
    }
    void release(){
        if(!busy)engine.close();
    }
    void updateIdleDelay(){
        idle.setInitialDelay(resource()==Resource.STANDARD ? 180000 : Math.max(45000,(int)seconds.getValue()*2000));
    }
    void stop() {
        running = false;
        timer.stop();
        epoch++;
        discardPreview();
        idle.stop(); previous=null; engine.close(); outline.status("정지");
        language.setEnabled(true);
        quality.setEnabled(true);
        resources.setEnabled(true);
        seconds.setEnabled(true);
        start.setText("번역 시작");
        state.setText("일시 정지"); syncTray(); save();
    }
    static int nextDelay(int interval, long elapsed) {
        return (int)Math.max(0L, interval - elapsed);
    }
    record Reading(BufferedImage image, OcrLayout layout, String translation) {
        String source(){return layout==null ? null : layout.source();}
    }
    OcrLayout previousLayout, retryLayout;
    long lastRead;
    record TranslationKey(String profile,String language,String source,TranslationContext.Mode mode,String reference) {
        TranslationKey(String profile,String language,String source){
            this(profile,language,source,TranslationContext.Mode.BASIC,"");
        }
    }
    // Only the single capture worker accesses this cache. No screenshots or disk storage.
    final LinkedHashMap<TranslationKey,String> translations=new LinkedHashMap<>(32,.75f,true);

    void progress(int id,String badge,String message){
        SwingUtilities.invokeLater(()->{
            if(epoch==id){outline.status(badge);state.setText(message);}
        });
    }
    BufferedImage sample(int id,Rectangle rect) throws Exception {
        if(epoch!=id) throw new CancellationException();
        var covered=new FutureTask<Boolean>(()->epoch!=id || Arrays.stream(windows()).anyMatch(this::overlaps));
        SwingUtilities.invokeLater(covered);
        if(covered.get()) throw new CancellationException();
        return RegionPicker.capture(rect);
    }
    static long millis(){return TimeUnit.NANOSECONDS.toMillis(System.nanoTime());}

    Reading readStable(int id,Rectangle rect,BufferedImage last,String code,String profile,Resource policy) throws Exception {
        return readStable(id,rect,last,code,profile,policy,TranslationContext.BASIC);
    }
    Reading readStable(int id,Rectangle rect,BufferedImage last,String code,String profile,Resource policy,
                       TranslationContext.Snapshot snapshot) throws Exception {
        BufferedImage first=sample(id,rect);
        if(identical(last,first)) return new Reading(last,null,null);
        long start=millis();
        StableFrame frame=new StableFrame(last==null ? first : last,start);
        BackgroundMotion motion=last!=null && previousLayout!=null && !previousLayout.source().isBlank()
                && start-lastRead<BackgroundMotion.REFRESH_MS && last.getWidth()==first.getWidth()
                && last.getHeight()==first.getHeight() ? new BackgroundMotion(last,previousLayout.boxes()) : null;
        if(motion!=null) motion.observe(last,first);
        if(last!=null) frame.observe(first,start);
        progress(id,"WAIT","글자 안정화 대기 중…");
        boolean stable=false;
        while(!stable && millis()-start<StableFrame.LIMIT_MS){
            Thread.sleep(StableFrame.SAMPLE_MS);
            BufferedImage next=sample(id,rect);
            if(motion!=null){
                motion.observe(frame.image(),next);
                if(millis()-start>=StableFrame.QUIET_MS && motion.backgroundOnly(next))
                    return new Reading(last,null,null);
            }
            stable=frame.observe(next,millis());
        }
        if(frame.matches(last)) return new Reading(last,null,null);
        engine.setProfile(profile,policy);
        progress(id,"OCR","화면 인식 중…");
        BufferedImage image=frame.image();
        OcrLayout layout=engine.recognize(code,image);
        if(epoch!=id) throw new CancellationException();
        // A long animation must not force translation of a partially typed sentence.
        // Also catch text appearing while the OCR process was starting.
        if(!stable) Thread.sleep(StableFrame.QUIET_MS);
        BufferedImage check=sample(id,rect);
        if(!frame.matches(check)){
            if(stable) {
                progress(id,"WAIT","글자 안정화 재확인 중…");
                Thread.sleep(StableFrame.QUIET_MS);
                check=sample(id,rect);
            }
            if(!frame.matches(check)){
                progress(id,"OCR","화면 인식 중…");
                OcrLayout confirmed=engine.recognize(code,check);
                if(!OcrText.equivalent(layout.source(),confirmed.source())) return null;
                layout=confirmed;
                image=check;
            }
        }
        if(epoch!=id) throw new CancellationException();
        String source=layout.source();
        if(source.isBlank()) return new Reading(image,layout,"");
        String output=translateParts(id,layout,code,profile,snapshot);
        return new Reading(image,layout,output);
    }

    String cachedText(TranslationKey key){
        String cached=translations.get(key);
        if(cached!=null) return cached;
        TranslationKey match=null;
        for(var old:translations.reversed().keySet()){
            if(old.profile().equals(key.profile()) && old.language().equals(key.language())
                    && old.mode()==key.mode() && old.reference().equals(key.reference())
                    && OcrText.equivalent(old.source(),key.source())){
                match=old;
                break;
            }
        }
        return match==null ? null : translations.get(match);
    }

    String translateParts(int id,OcrLayout layout,String code,String profile) throws IOException {
        return translateParts(id,layout,code,profile,TranslationContext.BASIC);
    }
    String translateParts(int id,OcrLayout layout,String code,String profile,TranslationContext.Snapshot snapshot) throws IOException {
        String reference=snapshot.reference(layout.source());
        var output=new StringBuilder();
        boolean started=false;
        for(String part:layout.paragraphs()){
            if(epoch!=id) throw new CancellationException();
            if(!output.isEmpty()) output.append('\n');
            var key=new TranslationKey(profile,code,part,snapshot.mode(),reference);
            String result=cachedText(key);
            if(result==null){
                boolean first=!started;
                started=true;
                String prefix=output.toString();
                SwingUtilities.invokeLater(()->{
                    if(epoch!=id) return;
                    if(first){
                        outline.status("번역 중");
                        state.setText("번역 중 · 긴 글은 1분 이상 걸릴 수 있습니다");
                    }
                    startPreview(layout.source(),prefix);
                });
                result=engine.translate(code,part,reference,partial->SwingUtilities.invokeLater(()->{
                    if(epoch==id) appendPreview(partial);
                }));
                translations.put(key,result);
                if(translations.size()>32) translations.pollFirstEntry();
            }
            output.append(result);
        }
        return output.toString();
    }
    void schedule(long started) {
        if (!running) return;
        int delay=nextDelay(timer.getDelay(),TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-started));
        timer.setInitialDelay(resource()==Resource.STANDARD ? delay : Math.max(2000,delay));
        timer.restart();
    }
    void capture() {
        long started = System.nanoTime();
        if (busy || editing || picking || region==null) return;
        if (Arrays.stream(windows()).anyMatch(this::overlaps)) {
            outline.status("가림");
            state.setText("창이 캡처 영역과 겹칩니다. 창을 옮기거나 숨겨 주세요.");
            schedule(started);
            return;
        }
        submit(null);
    }
    void finishWork(){
        busy=false;
        pick.setEnabled(true);
        updateStrategy();
        if(!running){
            language.setEnabled(true);
            quality.setEnabled(true);
            resources.setEnabled(true);
            start.setEnabled(true);
        }
        syncTray();
    }
    void submit(OcrLayout retry){
        long started=System.nanoTime();
        int id = epoch;
        String profile = PROFILES[selectedLevel()];
        Resource policy=resource();
        Rectangle rect = retry==null ? new Rectangle(region) : null;
        String code = CODES[language.getSelectedIndex()];
        BufferedImage last = previous;
        var snapshot=context.snapshot(selectedStrategy(),millis());
        busy = true;
        updateStrategy();
        if(retry!=null){
            language.setEnabled(false);
            quality.setEnabled(false);
            resources.setEnabled(false);
            start.setEnabled(running);
            pick.setEnabled(false);
            syncTray();
            state.setText("현재 원문 다시 번역 중…");
        } else outline.status("REC");
        worker.execute(() -> {
            try {
                Reading result;
                if(retry==null) result=readStable(id,rect,last,code,profile,policy,snapshot);
                else {
                    engine.setProfile(profile,policy);
                    result=new Reading(last,retry,translateParts(id,retry,code,profile,snapshot));
                }
                SwingUtilities.invokeLater(() -> {
                    finishWork();
                    if (epoch != id) { engine.close(); if (running) capture(); return; }
                    if(result==null){
                        outline.status("WAIT");
                        state.setText("글자 안정화 대기 중…");
                        if(!idle.isRunning()) idle.restart();
                        schedule(started);
                        return;
                    }
                    previous = result.image();
                    boolean same=result.source()==null;
                    outline.status(!running ? "정지" : same ? "REC" : "완료");
                    if(!same) {
                        previousLayout=result.layout();
                        if(!result.source().isBlank()) retryLayout=result.layout();
                        lastRead=millis();
                        idle.restart();
                    }
                    else if(!idle.isRunning()) release();
                    if(!same) finishReading(result.source(),result.translation());
                    String time = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss"));
                    state.setText(time+"   ·   "+(result.layout()!=null && result.source().isBlank() ? "인식한 글자가 없습니다" :
                            same ? "화면 변화 없음" : String.format("번역 완료 · %.1f초", (System.nanoTime()-started)/1e9)));
                    schedule(started);
                });
            } catch (Exception ex) {
                if(!(ex instanceof CancellationException)) engine.close();
                SwingUtilities.invokeLater(() -> {
                    finishWork();
                    if (epoch != id) { engine.close(); if (running) capture(); return; }
                    if(ex instanceof CancellationException){
                        if(!idle.isRunning()) release();
                        outline.status("가림");
                        state.setText("창이 캡처 영역과 겹칩니다. 창을 옮기거나 숨겨 주세요.");
                        schedule(started);
                        return;
                    }
                    stop();
                    showSettings();
                    state.setText("처리 실패 · "+ex.getMessage());
                    state.setToolTipText(ex.toString());
                });
            }
        });
    }
    static final class Engine {
        volatile Process p;
        String profile = "normal";
        Resource resource=Resource.STANDARD;
        void setProfile(String value, Resource policy) {
            if (!value.equals(profile) || resource!=policy) {
                close();
                p = null;
                profile = value;
                resource = policy;
            }
        }
        BufferedReader reader;
        long ocrRequests, translationRequests;
        OcrLayout recognize(String code, BufferedImage image) throws IOException {
            ocrRequests++;
            return OcrLayout.parse(run("LAYOUT "+code,png(image)));
        }
        String translate(String code,String text,String reference,java.util.function.Consumer<String> token) throws IOException {
            translationRequests++;
            String request="TR "+code;
            if(!reference.isEmpty()) request="CTX "+code+" "+Base64.getEncoder().encodeToString(reference.getBytes(UTF_8));
            return run(request,text.getBytes(UTF_8),(unused,partial)->token.accept(partial))[1];
        }
        String[] run(String code,byte[] png) throws IOException {
            return run(code, png, (source, partial) -> {});
        }
        String[] run(String code,byte[] png, java.util.function.BiConsumer<String,String> update) throws IOException {
            if (p==null || !p.isAlive()) {
                var process = new ProcessBuilder(HOME.resolve("engine/python/python.exe").toString(),"-B","engine.py")
                        .directory(HOME.toFile()).redirectError(ProcessBuilder.Redirect.DISCARD);
                process.environment().put("SCREENKO_PROFILE", profile);
                process.environment().put("SCREENKO_ECO", resource==Resource.STANDARD ? "0" : "1");
                if(resource==Resource.CPU) process.environment().put("SCREENKO_LAYERS","0");
                Process child = process.start();
                p = child;
                reader = child.inputReader(UTF_8);
            }
            Process child=p;
            if(child==null)throw new IOException("번역이 중단되었습니다.");
            var stream = child.getOutputStream();
            stream.write((code+" ").getBytes(UTF_8));
            stream.write(Base64.getEncoder().encode(png));
            stream.write(10);
            stream.flush();
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.startsWith("SRC ")) update.accept(unpack(line.substring(4)), null);
                else if (line.startsWith("ADD ")) update.accept(null, unpack(line.substring(4)));
                else return decode(line);
            }
            throw new IOException("엔진이 종료되었습니다. Setup.cmd로 다시 확인하세요.");
        }
        static String unpack(String value) {
            return new String(Base64.getDecoder().decode(value), UTF_8);
        }
        static String[] decode(String line) throws IOException {
            if (line==null) throw new IOException("엔진이 종료되었습니다. Setup.cmd로 다시 확인하세요.");
            String[] parts = line.split(" ",-1);
            if (parts[0].equals("ERR") && parts.length==2)
                throw new IOException(new String(Base64.getDecoder().decode(parts[1]),UTF_8));
            if (!parts[0].equals("OK") || parts.length!=3) throw new IOException("엔진 응답 오류");
            return new String[]{new String(Base64.getDecoder().decode(parts[1]),UTF_8),
                    new String(Base64.getDecoder().decode(parts[2]),UTF_8)};
        }
        void close() {
            Process child = p;
            p=null;
            if (child!=null) child.destroyForcibly();
        }
    }
    public static void main(String[] args) {
        if(args.length==1 && args[0].equals("--check-install")){
            // Exercise the packaged JVM, native window module and private Python together.
            Path log=HOME.resolve("engine/install.log");
            try {
                if(!WinClick.available) throw new IOException("ScreenKoWindow.dll");
                var check=new ProcessBuilder(HOME.resolve("engine/python/python.exe").toString(),
                        "-B","engine.py","--check-install").directory(HOME.toFile())
                        .redirectErrorStream(true).redirectOutput(log.toFile());
                check.environment().put("SCREENKO_PROFILE","low");
                check.environment().put("SCREENKO_ECO","1");
                Process child=check.start();
                if(!child.waitFor(150,TimeUnit.SECONDS)){
                    child.destroyForcibly();
                    throw new IOException("Engine check timed out");
                }
                if(child.exitValue()==0) Files.writeString(HOME.resolve("engine/ready"),"1.2.0");
            } catch(Exception error){
                try{ Files.writeString(log,error.toString()); }catch(IOException ignored){}
            }
            return;
        }
        SwingUtilities.invokeLater(() -> {
            for (String key : new String[]{"Button.font","CheckBox.font","ComboBox.font","Spinner.font","Label.font","OptionPane.messageFont"})
                UIManager.put(key,font(14));
            ImageIO.setUseCache(false);
            new ScreenKo().open();
        });
    }
}
