using System;
using System.Diagnostics;
using System.Drawing;
using System.IO;
using System.IO.Compression;
using System.Reflection;
using System.Security.Cryptography;
using System.Threading;
using System.Threading.Tasks;
using System.Windows.Forms;
using Microsoft.Win32;

[assembly: AssemblyTitle("ScreenKo 설치")]
[assembly: AssemblyVersion("1.2.0.0")]

public class Package {
    public const string Light="https://huggingface.co/mydubber-org/m2m100-418M-ct2-int8/resolve/71ff251591f41fa743595db5577a144460d77296/model.bin";
    public const string Gemma="https://huggingface.co/mradermacher/translategemma-4b-it-GGUF/resolve/d37868f759d2f817a43d28dd80cf9f982ffa62fd/translategemma-4b-it.Q4_K_M.gguf";
    const long LightBytes=490667752L, GemmaBytes=2489909760L;
    readonly string root;
    readonly Action<int,string> report;
    readonly CancellationToken cancel;
    public Package(string path,Action<int,string> progress,CancellationToken token){
        root=Path.GetFullPath(path);
        report=progress;
        cancel=token;
    }
    public static Stream Resource(string id){return typeof(Package).Assembly.GetManifestResourceStream(id);}
    static bool Valid(string file,long length,string expected){
        if(!File.Exists(file) || new FileInfo(file).Length!=length) return false;
        using(var stream=File.OpenRead(file))
        using(var sha=SHA256.Create())
            return BitConverter.ToString(sha.ComputeHash(stream)).Replace("-","")==expected;
    }
    static string Q(string text){return "\""+text+"\"";}
    const string LogName="ScreenKo-setup.log";
    string logPath;
    int reusedModels;
    public void Log(string message){
        if(logPath==null)return;
        try {
            File.AppendAllText(logPath,DateTime.Now.ToString("yyyy-MM-dd HH:mm:ss")+"  "+message+Environment.NewLine);
        } catch(IOException){} catch(UnauthorizedAccessException){}
    }
    public static string Size(long bytes){
        if(bytes<1000)return bytes+" B";
        if(bytes<1000000)return (bytes/1000.0).ToString("0.#")+" KB";
        if(bytes<1000000000)return (bytes/1000000.0).ToString("0.##")+" MB";
        return (bytes/1000000000.0).ToString("0.###")+" GB";
    }
    void Stage(int percent,string message){
        Log(message);
        report(percent,message);
    }
    public string ReuseNote {
        get {return reusedModels==0 ? "" : "기존 번역 모델 "+reusedModels+"개 재사용 · ";}
    }
    bool Download(string rel,string url,string label,long bytes,string hash,int start,int weight){
        string file=Target(rel), part=Target(rel+".part");
        Stage(start,label+" 확인 중 · "+Size(bytes));
        if(Valid(file,bytes,hash)){
            Stage(start+weight,label+" 기존 파일 검증 완료 · 재사용");
            return true;
        }
        Directory.CreateDirectory(Path.GetDirectoryName(file));
        string reason="";
        for(int attempt=1;attempt<=2;attempt++){
            cancel.ThrowIfCancellationRequested();
            if(File.Exists(part) && new FileInfo(part).Length>=bytes && !Valid(part,bytes,hash)) File.Delete(part);
            long previous=File.Exists(part)?new FileInfo(part).Length:0;
            if(previous<bytes){
                string prefix=label+(attempt==2?" 자동 재시도 (2/2)":" 다운로드");
                Stage(start,prefix+" · "+new Uri(url).Host+" · "+Size(previous)+" / "+Size(bytes));
                var info=new ProcessStartInfo(Path.Combine(Environment.SystemDirectory,"curl.exe"),
                    "--disable --proto =https --proto-redir =https -fsSL --connect-timeout 25 --speed-limit 1024 --speed-time 90 "+
                    (previous>0?"-C - ":"")+"-o "+Q(part)+" "+Q(url)){CreateNoWindow=true,UseShellExecute=false};
                var clock=Stopwatch.StartNew();
                long lastChange=0, sample=0, lastWait=0;
                using(var child=Process.Start(info)){
                    while(!child.WaitForExit(350)){
                        long now=clock.ElapsedMilliseconds;
                        long n=File.Exists(part)?new FileInfo(part).Length:0;
                        if(n!=previous)lastChange=now;
                        long idle=(now-lastChange)/1000;
                        if(cancel.IsCancellationRequested || idle>=30){
                            try{child.Kill();}catch(InvalidOperationException){}
                            child.WaitForExit();
                            cancel.ThrowIfCancellationRequested();
                            break;
                        }
                        string detail=Size(n)+" / "+Size(bytes)+" · ";
                        if(idle>=3){
                            detail+="응답 대기 "+idle+"초 (최대 30초)";
                            if(idle-lastWait>=5){Log(prefix+" "+detail);lastWait=idle;}
                        }else{
                            detail+=Size(Math.Max(0,n-previous)*1000/Math.Max(1,now-sample))+"/s";
                            lastWait=0;
                        }
                        report(start+(int)(weight*Math.Min(n,bytes)/bytes),prefix+"\n"+detail);
                        previous=n;
                        sample=now;
                    }
                    cancel.ThrowIfCancellationRequested();
                    if(child.ExitCode!=0){
                        reason=clock.ElapsedMilliseconds-lastChange>=30000?"30초 동안 전송 없음":"curl 오류 "+child.ExitCode;
                        if(child.ExitCode==33 && File.Exists(part)) File.Delete(part);
                        Log(label+" "+reason+" · "+Size(previous));
                        if(attempt==1)continue;
                        throw new IOException(label+" 다운로드 실패 ("+reason+"). 인터넷 연결과 디스크 공간을 확인한 뒤 다시 시도하세요.");
                    }
                }
            }
            Stage(start+weight,label+" 무결성 확인 중 · "+Size(bytes));
            if(Valid(part,bytes,hash)){
                if(File.Exists(file)) File.Replace(part,file,null);
                else File.Move(part,file);
                Log(label+" SHA-256 확인 완료");
                return false;
            }
            File.Delete(part);
            Log(label+" 무결성 검증 실패");
        }
        throw new IOException(label+" 파일 검증 실패. 설치 파일을 다시 실행하세요.");
    }
    string Target(string relative){
        string path=Path.GetFullPath(Path.Combine(root,relative));
        if(!path.StartsWith(root+"\\",StringComparison.OrdinalIgnoreCase))
            throw new IOException("설치 경로 오류");
        for(string item=path;item!=root;item=Path.GetDirectoryName(item))
            if((File.Exists(item)||Directory.Exists(item)) && (File.GetAttributes(item)&FileAttributes.ReparsePoint)!=0)
                throw new IOException("연결된 설치 경로를 사용할 수 없습니다.");
        return path;
    }
    void Extract(ZipArchive zip,string kind,StreamWriter manifest){
        string prefix;
        switch(kind){
            case "wheel": prefix="engine/python/ocr5/"; break;
            case "python": prefix="engine/python/"; break;
            case "java": prefix="runtime/"; break;
            case "llama": prefix="engine/llama/"; break;
            case "app": prefix=""; break;
            default: throw new InvalidDataException(kind);
        }
        foreach(var entry in zip.Entries){
            cancel.ThrowIfCancellationRequested();
            if(entry.Name.Length==0)continue;
            string name=entry.FullName;
            if(kind=="java")name=name.Substring(name.IndexOf('/')+1);
            if(kind=="wheel" && name.StartsWith("cv2/opencv_videoio_ffmpeg",StringComparison.OrdinalIgnoreCase))continue;
            if(kind=="llama" && !name.StartsWith("ggml") && name!="llama-server.exe" &&
               name!="llama-server-impl.dll" && name!="llama-common.dll" && name!="llama.dll" &&
               name!="mtmd.dll" && name!="libomp.dll" && !name.StartsWith("LICENSE"))continue;
            string path=Target(prefix+name);
            manifest.WriteLine(prefix+name);
            Directory.CreateDirectory(Path.GetDirectoryName(path));
            using(var src=entry.Open())
            using(var dest=File.Create(path))src.CopyTo(dest);
        }
    }
    // Both CTranslate2 and llama-server crash with the 14.32 C++ library.
    internal static bool RuntimeReady(string directory){
        foreach(string name in new[]{"msvcp140.dll","vcruntime140.dll","vcruntime140_1.dll","vcomp140.dll"}){
            string path=Path.Combine(directory,name);
            if(!File.Exists(path))return false;
            var info=FileVersionInfo.GetVersionInfo(path);
            if(new Version(info.FileMajorPart,info.FileMinorPart)<new Version(14,50))return false;
        }
        return true;
    }

    void Dependencies(StreamWriter manifest){
        string[] lines;
        using(var reader=new StreamReader(Resource("downloads")))
            lines=reader.ReadToEnd().Split(new[]{'\r','\n'},StringSplitOptions.RemoveEmptyEntries);
        int i=0;
        foreach(string line in lines){
            string[] fields=line.Split('|');
            string kind=fields[0],url=fields[3],name=Path.GetFileName(new Uri(url).AbsolutePath);
            int progress=1+19*i/lines.Length;
            int next=1+19*(++i)/lines.Length;
            string label="["+i+"/"+lines.Length+"] "+name.Split('-')[0];
            if(kind=="vc" && RuntimeReady(Environment.SystemDirectory)){
                Stage(next,label+" 기존 Visual C++ 사용");
                continue;
            }
            string rel=(kind=="model"?"engine/model/":"downloads/")+name;
            string path=Target(rel);
            Target(rel+".part");
            manifest.WriteLine(rel);
            manifest.WriteLine(rel+".part");
            manifest.Flush();
            Download(rel,url,label,long.Parse(fields[2]),fields[1],progress,next-progress);
            if(kind=="model")continue;
            if(kind=="vc"){
                Stage(next,"Microsoft Visual C++ 설치 창에서 설치를 완료하세요.");
                using(var proc=Process.Start(new ProcessStartInfo(path,"/install /norestart"){UseShellExecute=true})){
                    proc.WaitForExit();
                    if(proc.ExitCode!=0 && proc.ExitCode!=3010 && proc.ExitCode!=1638)
                        throw new IOException("Visual C++ 설치 실패 ("+proc.ExitCode+")");
                    Log("Visual C++ x64 exit="+proc.ExitCode);
                    if(!RuntimeReady(Environment.SystemDirectory))
                        throw new IOException("Visual C++ x64 14.50 이상이 필요합니다. Windows를 다시 시작한 후 설치를 다시 실행하세요.");
                }
            }else{
                Stage(next,label+" 압축 해제 중");
                using(var stream=File.OpenRead(path))
                using(var zip=new ZipArchive(stream,ZipArchiveMode.Read))Extract(zip,kind,manifest);
            }
        }
        File.WriteAllText(Target("engine/python/python312._pth"),"python312.zip\n.\nocr5\nimport site\n");
    }
    public void InstallFiles(){
        Directory.CreateDirectory(root);
        string manifest=Target("ScreenKo.files");
        if(!File.Exists(Target("licenses/downloads.lock"))){
            // A failed 1.1.0 first install leaves just the manifest, before extraction.
            if(File.Exists(manifest)){
                using(var reader=File.OpenText(manifest)){
                    var first=reader.ReadLine();
                    if(first!=null && first!="licenses/downloads.lock")
                        throw new IOException("Windows 설정에서 기존 ScreenKo 앱만 먼저 제거하세요. 개인 설정은 유지됩니다.");
                }
            }
            foreach(string entry in Directory.GetFileSystemEntries(root))
                if(entry!=manifest && Path.GetFileName(entry)!=LogName && Path.GetFileName(entry)!="screenko.properties") throw new IOException("기존 폴더에 다른 파일이 있습니다. "+root);
        }else if(!File.Exists(manifest)){
            throw new IOException("설치 목록이 없습니다. 설치 폴더를 확인하세요. "+root);
        }
        if((File.GetAttributes(root)&FileAttributes.ReparsePoint)!=0) throw new IOException("설치 경로를 확인하세요.");
        var app=Path.Combine(root,"ScreenKo.exe");
        if(File.Exists(app)){
            try{using(File.Open(app,FileMode.Open,FileAccess.ReadWrite,FileShare.None)){}}
            catch(IOException){throw new IOException("트레이에서 ScreenKo를 종료한 뒤 다시 시도하세요.");}
        }
        string light=@"engine\model\model.bin",gemma=@"engine\translate.gguf";
        long required=1600000000L;
        if(!File.Exists(Path.Combine(root,light))) required+=LightBytes;
        if(!File.Exists(Path.Combine(root,gemma))) required+=GemmaBytes;
        if(new DriveInfo(Path.GetPathRoot(root)).AvailableFreeSpace<required) throw new IOException("설치 드라이브에 약 5GB의 여유 공간이 필요합니다.");
        logPath=Target(LogName);
        reusedModels=0;
        Log("ScreenKo 1.2.0 설치 시작");
        using(var data=Resource("payload"))
        using(var zip=new ZipArchive(data,ZipArchiveMode.Read)){
            using(var list=new StreamWriter(manifest,false)){
                list.WriteLine("licenses/downloads.lock");
                list.WriteLine(LogName);
                list.WriteLine(light);
                list.WriteLine(gemma);
                list.WriteLine(light+".part");
                list.WriteLine(gemma+".part");
                list.WriteLine(@"engine\ready");
                list.WriteLine(@"engine\install.log");
                string ready=Target(@"engine\ready");
                if(File.Exists(ready)) File.Delete(ready);
                Extract(zip,"app",list);
                list.Flush();
                Dependencies(list);
            }
            if(Download(light,Light,"경량 번역 모델",LightBytes,"590E9C7E229E84DE8AFFE7B15487660A286D3D76E44A4CA10E33099B198D9A76",20,13)) reusedModels++;
            if(Download(gemma,Gemma,"고품질 번역 모델",GemmaBytes,"81200D03E843D2EC1ECE6EEAFE7D13CB6E5211E1FCD336ADE55790B683A08330",33,62)) reusedModels++;
        }
        Stage(96,ReuseNote+"오프라인 OCR 및 번역 엔진 확인 중");
        var test=new ProcessStartInfo(app,"--check-install"){
            WorkingDirectory=root,UseShellExecute=false,CreateNoWindow=true};
        test.EnvironmentVariables["PATH"]=Environment.SystemDirectory;
        using(var p=Process.Start(test)){
            if(!p.WaitForExit(180000)){p.Kill();throw new IOException("엔진 확인 시간이 초과되었습니다.");}
            if(p.ExitCode!=0 || !File.Exists(Path.Combine(root,@"engine\ready")))
                throw new IOException("실행 환경 확인 실패. 설치 기록을 확인하세요.\n"+Path.Combine(root,@"engine\install.log"));
        }
        foreach(string line in File.ReadAllLines(manifest))
            if(line.StartsWith("downloads/",StringComparison.Ordinal))File.Delete(Target(line));
        Log("오프라인 엔진 검사 완료");
    }
    public void Register(bool desktop){
        var exe=Path.Combine(root,"ScreenKo.exe");
        dynamic shell=Activator.CreateInstance(Type.GetTypeFromProgID("WScript.Shell"));
        foreach(var folder in new[]{Environment.SpecialFolder.Programs,Environment.SpecialFolder.DesktopDirectory}){
            if(!desktop && folder==Environment.SpecialFolder.DesktopDirectory)continue;
            dynamic link=shell.CreateShortcut(Path.Combine(Environment.GetFolderPath(folder),"ScreenKo.lnk"));
            link.TargetPath=exe;
            link.WorkingDirectory=root;
            link.Save();
        }
        using(var key=Registry.CurrentUser.CreateSubKey(@"Software\Microsoft\Windows\CurrentVersion\Uninstall\ScreenKo")){
            key.SetValue("DisplayName","ScreenKo");
            key.SetValue("DisplayVersion","1.2.0");
            key.SetValue("DisplayIcon",exe);
            key.SetValue("InstallLocation",root);
            key.SetValue("UninstallString",Q(Path.Combine(root,"Uninstall.exe")));
            key.SetValue("NoModify",1);
            key.SetValue("NoRepair",1);
        }
    }
}

sealed class Setup : Form {
    readonly string root=Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),"Programs","ScreenKo");
    readonly CheckBox desktop=new CheckBox{Text="바탕화면에 바로가기 만들기",Checked=true};
    readonly ProgressBar progress=new ProgressBar();
    readonly Label status=new Label{Text="필요한 경우 Microsoft Visual C++ 설치 창이 열립니다."};
    readonly Button install=new Button{Text="동의하고 설치",BackColor=Color.FromArgb(0,112,99),ForeColor=Color.White,FlatStyle=FlatStyle.Flat};
    readonly Button terms=new Button{Text="모델 약관 보기"};
    CancellationTokenSource pending;
    bool complete;
    void Place(Control item,int x,int y,int w,int h){item.SetBounds(x,y,w,h);Controls.Add(item);}
    Setup(){
        Text="ScreenKo 설치";
        Font=new Font("Malgun Gothic",10);
        AutoScaleMode=AutoScaleMode.Dpi;
        FormBorderStyle=FormBorderStyle.FixedDialog;
        MaximizeBox=false;
        StartPosition=FormStartPosition.CenterScreen;
        BackColor=Color.White;
        ClientSize=new Size(560,366);
        Place(new Label{Text="ScreenKo",Font=new Font(Font.FontFamily,21,FontStyle.Bold),ForeColor=Color.FromArgb(0,112,99)},26,16,500,48);
        Place(new Label{Text="화면 속 영어 · 일본어 · 중국어를 한국어로 번역합니다.\n모델과 실행 환경 약 3.3GB 다운로드  /  여유 공간 5GB 필요"},30,74,508,56);
        Place(desktop,30,136,470,28);
        status.AutoEllipsis=true;
        Place(status,30,166,510,44);
        Place(progress,30,212,500,13);
        Place(new Label{Text="동의하고 설치를 누르면 TranslateGemma에 적용되는 Gemma 이용 약관과\n제3.2조의 사용 제한 정책을 준수하는 데 동의합니다.",ForeColor=Color.DimGray,Font=new Font(Font.FontFamily,9)},30,250,512,40);
        Place(terms,30,298,150,42);
        Place(install,366,298,164,42);
        terms.Click+=(s,e)=>{
            using(var dialog=new Form{Text="Gemma 이용 약관 및 사용 제한",Size=new Size(720,540),StartPosition=FormStartPosition.CenterParent})
            using(var a=new StreamReader(Package.Resource("terms")))
            using(var b=new StreamReader(Package.Resource("policy"))){
                dialog.Controls.Add(new TextBox{Multiline=true,ReadOnly=true,Dock=DockStyle.Fill,ScrollBars=ScrollBars.Vertical,
                    Text=a.ReadToEnd()+"\r\n\r\n"+b.ReadToEnd(),Font=Font});
                dialog.ShowDialog(this);
            }
        };
        install.Click+=Install;
        FormClosing+=(s,e)=>{if(pending!=null){pending.Cancel();e.Cancel=true;status.Text="설치 중지 중…";}};
    }
    async void Install(object sender,EventArgs e){
        if(complete){
            Process.Start(new ProcessStartInfo(Path.Combine(root,"ScreenKo.exe")){WorkingDirectory=root});
            Close();return;
        }
        if(pending!=null){pending.Cancel();return;}
        pending=new CancellationTokenSource();
        progress.Value=0;
        desktop.Enabled=false;
        install.Text="중지";
        var package=new Package(root,(n,text)=>BeginInvoke((Action)(()=>{progress.Value=Math.Max(progress.Value,n);status.Text=text;})),pending.Token);
        try{
            await Task.Run((Action)package.InstallFiles);
            package.Register(desktop.Checked);
            complete=true;progress.Value=100;
            status.Text=package.ReuseNote+"설치가 완료되었습니다.";
            package.Log(status.Text);
            install.Text="ScreenKo 실행";
        }catch(OperationCanceledException){package.Log("사용자 중지");status.Text="설치가 중지되었습니다. 다시 시도하면 이어받습니다.";}
        catch(Exception err){
            package.Log("오류 "+err.Message);
            status.Text="설치 실패 · "+err.Message;
            string log=Path.Combine(root,"ScreenKo-setup.log");
            MessageBox.Show(this,err.Message+(File.Exists(log)?"\n\n설치 기록\n"+log:""),"ScreenKo 설치",MessageBoxButtons.OK,MessageBoxIcon.Warning);}
        finally{pending.Dispose();pending=null;if(!complete){install.Text="다시 시도";desktop.Enabled=true;}}
    }
    [STAThread] static void Main(){
        bool owner;
        using(var guard=new Mutex(true,@"Local\ScreenKo-Setup-1",out owner)){
            if(!owner){MessageBox.Show("설치 프로그램이 이미 실행 중입니다.");return;}
            Application.EnableVisualStyles();
            Application.Run(new Setup());
        }
    }
}
