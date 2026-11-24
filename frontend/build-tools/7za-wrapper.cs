using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.IO;
using System.Text;

class SevenZipWrapper
{
    static int Main(string[] args)
    {
        var list = new List<string>(args);
        if (list.Count > 0 && list[0] == "x") list.Insert(1, "-xr!darwin");
        var sb = new StringBuilder();
        foreach (var a in list) { sb.Append('"').Append(a.Replace("\"", "\\\"")).Append('"').Append(' '); }
        var psi = new ProcessStartInfo();
        psi.FileName = Path.Combine(AppDomain.CurrentDomain.BaseDirectory, "7za-real.exe");
        psi.Arguments = sb.ToString();
        psi.UseShellExecute = false;
        var p = Process.Start(psi);
        p.WaitForExit();
        return p.ExitCode;
    }
}