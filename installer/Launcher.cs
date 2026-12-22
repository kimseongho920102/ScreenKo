using System;
using System.Diagnostics;
using System.IO;
using System.Windows.Forms;

static class Launcher {
    [STAThread] static int Main(string[] args) {
        string root=AppDomain.CurrentDomain.BaseDirectory;
        bool check=args.Length==1 && args[0]=="--check-install";
        try {
            var info=new ProcessStartInfo(Path.Combine(root,@"runtime\bin\javaw.exe"),
                @"-Dfile.encoding=UTF-8 -cp app\screen.jar ScreenKo"+(check?" --check-install":"")){
                WorkingDirectory=root,UseShellExecute=false
            };
            using(var process=Process.Start(info)){
                process.WaitForExit();
                return process.ExitCode;
            }
        } catch(Exception error) {
            if(!check) MessageBox.Show(error.Message,"ScreenKo");
            return 1;
        }
    }
}
