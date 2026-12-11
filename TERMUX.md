# 用 Termux 提交

以下假设仓库是 iqonli/ezBPM，本地放在 ~/ezBPM；如果不是，替换仓库地址或目录即可。只提交源码，手机上不用安装 Java、Gradle 或 Android SDK。

## 首次准备

```bash
pkg update
pkg install git gh unzip
termux-setup-storage
gh auth login
gh auth setup-git
```

termux-setup-storage 提示时允许访问文件。gh 登录选择 GitHub.com、HTTPS，并按提示通过浏览器登录。

首次配置提交身份（替换引号中的内容）：

```bash
git config --global user.name "你的GitHub用户名"
git config --global user.email "你的已验证邮箱或GitHub的noreply邮箱"
```

如果手机还没有仓库：

```bash
cd ~
gh repo clone iqonli/ezBPM
```

已有仓库就跳过 clone。仓库放在 Termux 的家目录，下载的 ZIP 放在 Android 的 Download 文件夹。

## 覆盖前先确认工作区

```bash
cd ~/ezBPM
git status --short
git pull --ff-only
```

如果 status 显示你自己的未提交修改，先提交或备份，再覆盖本次文件。不要删除仓库里的 .git 目录。

## 解压、复制和提交

把本次 ZIP 下载为 ezBPM-1.0.4-source.zip，然后执行：

```bash
unzip -o ~/storage/downloads/ezBPM-1.0.4-source.zip -d ~/ezbpm-update-104
cp -R ~/ezbpm-update-104/ezBPM-main/. ~/ezBPM/
cd ~/ezBPM
git status --short
git diff --stat
git add .
git diff --cached --stat
git commit -m "Release 1.0.4: sliders, native toolbar and tempo recovery"
git push origin main
```

`cp` 中的 `/.` 会带上 .github 工作流。若实际分支不是 main，最后一条换成你的分支名。push 被拒绝时先查看提示，不要使用强制推送。

## 查看结果

打开 GitHub 仓库的 Actions，查看 **Source checks and debug APK**。绿色通过后进入该次运行，在 Artifacts 下载 ezBPM-debug-运行编号。

**Build ezBPM APK** 是原来的正式签名发布流程，仍保留原有 secrets 要求。普通 Debug 检查和下载不依赖这些 secrets。**Backend emulator acceptance** 可在 Actions 页手动 Run workflow 执行界面检查。
