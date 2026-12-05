Set fso = CreateObject("Scripting.FileSystemObject")
rootDir = fso.GetParentFolderName(fso.GetParentFolderName(WScript.ScriptFullName))
Set WshShell = CreateObject("WScript.Shell")
WshShell.Run """" & rootDir & "\runtime\bin\aty-natapp.exe"" -config=""" & rootDir & "\runtime\natapp-config.ini""", 0, False
