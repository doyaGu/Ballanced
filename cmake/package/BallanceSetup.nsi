; Ballance setup for Windows: installs a package folder for the current user,
; without administrator rights, and copies the original game's data with
; Bin\Installer.exe.
;
;   makensis -INPUTCHARSET UTF8 -DVERSION=<x.y.z> -DARCH=x86|x64|arm64
;            -DPACKAGE_DIR=<package folder> -DFILE_LIST=<installed-files.txt>
;            -DOUTFILE=<setup.exe> -DICON=<icon> -DHOMEPAGE=<url> BallanceSetup.nsi
;
; FILE_LIST names every file of the package folder except README.txt and
; Bin\Player.ini, then its folders, deepest first and ending in a backslash.
; It is installed as installed-files.txt: updates and the uninstaller remove
; exactly these files, so mods that players add to the folders stay.

!ifndef VERSION | ARCH | PACKAGE_DIR | FILE_LIST | OUTFILE | ICON | HOMEPAGE
    !error "VERSION, ARCH, PACKAGE_DIR, FILE_LIST, OUTFILE, ICON and HOMEPAGE are required"
!endif

Unicode true
ManifestDPIAware true
SetCompressor /SOLID lzma
RequestExecutionLevel user

!include "MUI2.nsh"
!include "LogicLib.nsh"
!include "x64.nsh"

!define UNINSTALL_KEY "Software\Microsoft\Windows\CurrentVersion\Uninstall\Ballance"

Name "Ballance"
OutFile "${OUTFILE}"
InstallDir "$LOCALAPPDATA\Programs\Ballance"
InstallDirRegKey HKCU "${UNINSTALL_KEY}" "InstallLocation"
BrandingText "Ballance ${VERSION}"

VIProductVersion "${VERSION}.0"
VIAddVersionKey "ProductName" "Ballance"
VIAddVersionKey "ProductVersion" "${VERSION}"
VIAddVersionKey "FileVersion" "${VERSION}"
VIAddVersionKey "FileDescription" "Ballance Setup"
VIAddVersionKey "LegalCopyright" "Unofficial Ballance runtime"

Var GameDir

!define MUI_ICON "${ICON}"
!define MUI_UNICON "${ICON}"
!define MUI_ABORTWARNING

!insertmacro MUI_PAGE_WELCOME
!insertmacro MUI_PAGE_LICENSE "${PACKAGE_DIR}/LICENSE.txt"
!insertmacro MUI_PAGE_DIRECTORY

; The folder of the original game, which the game data is copied from.
!define MUI_PAGE_HEADER_TEXT "Game Data"
!define MUI_PAGE_HEADER_SUBTEXT "Choose your original Ballance folder."
!define MUI_DIRECTORYPAGE_TEXT_TOP "Ballance needs the data of the original game. Setup copies it from the folder of your original Ballance installation, the one that contains base.cmo; the original stays untouched.$\r$\n$\r$\nIf you do not have it at hand, continue without it: Ballance offers to install the game data when it starts."
!define MUI_DIRECTORYPAGE_TEXT_DESTINATION "Original Ballance folder"
!define MUI_DIRECTORYPAGE_VARIABLE $GameDir
!define MUI_PAGE_CUSTOMFUNCTION_PRE GameDataPre
!define MUI_PAGE_CUSTOMFUNCTION_SHOW GameDataShow
!define MUI_PAGE_CUSTOMFUNCTION_LEAVE GameDataLeave
!insertmacro MUI_PAGE_DIRECTORY

!insertmacro MUI_PAGE_INSTFILES

!define MUI_FINISHPAGE_RUN "$INSTDIR\Bin\Player.exe"
!define MUI_FINISHPAGE_RUN_TEXT "Start Ballance"
!define MUI_FINISHPAGE_SHOWREADME ""
!define MUI_FINISHPAGE_SHOWREADME_TEXT "Create a desktop shortcut"
!define MUI_FINISHPAGE_SHOWREADME_FUNCTION CreateDesktopShortcut
!define MUI_FINISHPAGE_SHOWREADME_NOTCHECKED
!insertmacro MUI_PAGE_FINISH

!insertmacro MUI_UNPAGE_CONFIRM
!insertmacro MUI_UNPAGE_INSTFILES

!insertmacro MUI_LANGUAGE "English"

Function .onInit
!if "${ARCH}" == "x64"
    ${IfNot} ${RunningX64}
        MessageBox MB_ICONSTOP "This Ballance setup needs 64-bit Windows. Download the 32-bit setup instead." /SD IDOK
        Abort
    ${EndIf}
!else if "${ARCH}" == "arm64"
    ${IfNot} ${IsNativeARM64}
        MessageBox MB_ICONSTOP "This Ballance setup needs Windows on Arm. Download the 64-bit or 32-bit setup instead." /SD IDOK
        Abort
    ${EndIf}
!endif
    ; The usual place of the original game; the game data page lets players change it.
    StrCpy $GameDir "$PROGRAMFILES32\Ballance"
FunctionEnd

Function GameDataPre
    ; An update keeps the game data that is already installed.
    ${If} ${FileExists} "$INSTDIR\base.cmo"
        StrCpy $GameDir ""
        Abort
    ${EndIf}
FunctionEnd

Function GameDataShow
    ; Disk space does not matter for the source folder.
    FindWindow $0 "#32770" "" $HWNDPARENT
    GetDlgItem $1 $0 1023
    ShowWindow $1 ${SW_HIDE}
    GetDlgItem $1 $0 1024
    ShowWindow $1 ${SW_HIDE}
FunctionEnd

Function GameDataLeave
    ${IfNot} ${FileExists} "$GameDir\base.cmo"
        MessageBox MB_YESNO|MB_ICONQUESTION "This folder does not contain base.cmo.$\r$\n$\r$\nContinue without the game data? Ballance offers to install it when it starts." IDYES skip
        Abort
skip:
        StrCpy $GameDir ""
    ${EndIf}
FunctionEnd

; Removes the files and then the empty folders that installed-files.txt lists.
!macro REMOVE_INSTALLED_FILES un
Function ${un}RemoveInstalledFiles
    ClearErrors
    FileOpen $0 "$INSTDIR\installed-files.txt" r
    ${IfNot} ${Errors}
        ${Do}
            FileRead $0 $1
            ${If} ${Errors}
                ${ExitDo}
            ${EndIf}
            ${Do}
                StrCpy $2 $1 1 -1
                ${If} $2 == "$\r"
                ${OrIf} $2 == "$\n"
                    StrCpy $1 $1 -1
                ${Else}
                    ${ExitDo}
                ${EndIf}
            ${Loop}
            StrCpy $2 $1 1 -1
            ${If} $1 == ""
            ${ElseIf} $2 == "\"
                StrCpy $1 $1 -1
                RMDir "$INSTDIR\$1"
            ${Else}
                Delete "$INSTDIR\$1"
            ${EndIf}
        ${Loop}
        FileClose $0
        Delete "$INSTDIR\installed-files.txt"
    ${EndIf}
FunctionEnd
!macroend
!insertmacro REMOVE_INSTALLED_FILES ""
!insertmacro REMOVE_INSTALLED_FILES "un."

Function CreateDesktopShortcut
    CreateShortcut "$DESKTOP\Ballance.lnk" "$INSTDIR\Bin\Player.exe"
FunctionEnd

Section "Ballance"
    SetShellVarContext current
    SetOutPath "$INSTDIR"

    ; Replace the files of an earlier version; settings, game data and mods stay.
    Call RemoveInstalledFiles
    File /r /x README.txt /x Player.ini "${PACKAGE_DIR}/*"
    File "/oname=installed-files.txt" "${FILE_LIST}"
    ; Player.ini holds the player's settings: install it only once.
    SetOverwrite off
    File "/oname=Bin\Player.ini" "${PACKAGE_DIR}/Bin/Player.ini"
    SetOverwrite on

    ; An update keeps the game data that is already installed, which holds the
    ; player's scores; a silent install, which skips the game data page, takes
    ; the game data from the usual place if it is there.
    ${If} $GameDir != ""
    ${AndIfNot} ${FileExists} "$INSTDIR\base.cmo"
    ${AndIf} ${FileExists} "$GameDir\base.cmo"
        DetailPrint "Copying the game data from $GameDir"
        ExecWait '"$INSTDIR\Bin\Installer.exe" "$GameDir"' $0
        ${If} $0 != 0
            MessageBox MB_ICONEXCLAMATION "The game data could not be copied from $GameDir. Ballance offers to install it when it starts." /SD IDOK
        ${EndIf}
    ${EndIf}

    CreateShortcut "$SMPROGRAMS\Ballance.lnk" "$INSTDIR\Bin\Player.exe"

    WriteUninstaller "$INSTDIR\Uninstall.exe"
    WriteRegStr HKCU "${UNINSTALL_KEY}" "DisplayName" "Ballance"
    WriteRegStr HKCU "${UNINSTALL_KEY}" "DisplayVersion" "${VERSION}"
    WriteRegStr HKCU "${UNINSTALL_KEY}" "DisplayIcon" "$INSTDIR\Bin\Player.exe"
    WriteRegStr HKCU "${UNINSTALL_KEY}" "Publisher" "Ballanced"
    WriteRegStr HKCU "${UNINSTALL_KEY}" "URLInfoAbout" "${HOMEPAGE}"
    WriteRegStr HKCU "${UNINSTALL_KEY}" "InstallLocation" "$INSTDIR"
    WriteRegStr HKCU "${UNINSTALL_KEY}" "UninstallString" '"$INSTDIR\Uninstall.exe"'
    WriteRegStr HKCU "${UNINSTALL_KEY}" "QuietUninstallString" '"$INSTDIR\Uninstall.exe" /S'
    WriteRegDWORD HKCU "${UNINSTALL_KEY}" "NoModify" 1
    WriteRegDWORD HKCU "${UNINSTALL_KEY}" "NoRepair" 1
SectionEnd

Section "Uninstall"
    SetShellVarContext current
    Delete "$SMPROGRAMS\Ballance.lnk"
    Delete "$DESKTOP\Ballance.lnk"
    DeleteRegKey HKCU "${UNINSTALL_KEY}"

    ; Only the files that setup installed: mods that players added stay.
    Call un.RemoveInstalledFiles
    Delete "$INSTDIR\Uninstall.exe"

    ; The game data holds the player's scores; keep it unless asked.
    MessageBox MB_YESNO|MB_ICONQUESTION|MB_DEFBUTTON2 "Also remove the game data, your scores and your settings?" /SD IDNO IDNO keep
    RMDir /r "$INSTDIR\3D Entities"
    RMDir /r "$INSTDIR\Sounds"
    RMDir /r "$INSTDIR\Text"
    RMDir /r "$INSTDIR\Textures"
    Delete "$INSTDIR\base.cmo"
    Delete "$INSTDIR\Database.tdb"
    Delete "$INSTDIR\Database.tdb.original"
    Delete "$INSTDIR\Bin\Player.ini"
    Delete "$INSTDIR\Bin\Player.log"
keep:
    RMDir "$INSTDIR\Bin"
    RMDir "$INSTDIR"
SectionEnd
