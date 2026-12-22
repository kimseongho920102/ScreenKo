using System;
using System.IO;
using System.Diagnostics;
using System.Windows.Forms;
using Microsoft.Win32;

class Uninstall {
    static readonly string Root=Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),"Programs","ScreenKo");
    [STAThread] static void Main(string[] args) {
        try {
            if(args.Length==0) {
                if(MessageBox.Show("ScreenKo와 번역 모델을 제거할까요?\n개인 설정은 유지합니다.","ScreenKo 제거",
                    MessageBoxButtons.YesNo,MessageBoxIcon.Question)!=DialogResult.Yes) return;
                string temp=Path.Combine(Path.GetTempPath(),"ScreenKo-remove-"+Guid.NewGuid()+".exe");
                File.Copy(Application.ExecutablePath,temp);
                Process.Start(temp,"remove");
                return;
            }
            if(args[0]!="remove") return;
            System.Threading.Thread.Sleep(700);
            if((File.GetAttributes(Root)&FileAttributes.ReparsePoint)!=0) throw new IOException("설치 폴더를 확인하세요.");
            string manifest=Path.Combine(Root,"ScreenKo.files");
            var files=File.ReadAllLines(manifest);
            string app=Path.Combine(Root,"ScreenKo.exe");
            if(File.Exists(app)) using(File.Open(app,FileMode.Open,FileAccess.ReadWrite,FileShare.None)) {}
            var dirs=new System.Collections.Generic.HashSet<string>();
            foreach(string rel in files){
                string file=Path.GetFullPath(Path.Combine(Root,rel));
                if(!file.StartsWith(Root+"\\",StringComparison.OrdinalIgnoreCase)) throw new IOException("설치 목록 오류");
                for(string d=Path.GetDirectoryName(file);d!=Root;d=Path.GetDirectoryName(d)){
                    if(Directory.Exists(d) && (File.GetAttributes(d)&FileAttributes.ReparsePoint)!=0)
                        throw new IOException("설치 폴더에 연결된 경로가 있습니다.");
                    dirs.Add(d);
                }
                if(File.Exists(file)) File.Delete(file);
            }
            foreach(var folder in new[]{Environment.SpecialFolder.DesktopDirectory,Environment.SpecialFolder.Programs})
                File.Delete(Path.Combine(Environment.GetFolderPath(folder),"ScreenKo.lnk"));
            Registry.CurrentUser.DeleteSubKeyTree(@"Software\Microsoft\Windows\CurrentVersion\Uninstall\ScreenKo",false);
            File.Delete(manifest);
            var paths=new System.Collections.Generic.List<string>(dirs);
            paths.Sort((a,b)=>b.Length.CompareTo(a.Length));
            paths.Add(Root);
            foreach(string dir in paths) if(Directory.Exists(dir) && Directory.GetFileSystemEntries(dir).Length==0) Directory.Delete(dir);
            MessageBox.Show("ScreenKo를 제거했습니다.","ScreenKo");
        } catch(Exception e){MessageBox.Show("트레이에서 ScreenKo를 종료한 뒤 다시 시도하세요.\n"+e.Message,"ScreenKo 제거");}
    }
}
