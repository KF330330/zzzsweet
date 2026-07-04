#!/bin/bash
# ZzzSweet 发版脚本
# 用法: ./release.sh 1.0.2

set -e

NEW_VERSION="$1"

if [ -z "$NEW_VERSION" ]; then
  echo "用法: ./release.sh <版本号>"
  echo "示例: ./release.sh 1.0.2"
  exit 1
fi

# 获取当前版本
CURRENT_VERSION=$(grep '"version"' electron-app/package.json | head -1 | sed 's/.*"version": "\(.*\)".*/\1/')
echo "当前版本: $CURRENT_VERSION"
echo "新版本:   $NEW_VERSION"
echo ""

# 获取当前 Android versionCode
CURRENT_VERSION_CODE=$(grep 'versionCode' android-app/app/build.gradle.kts | head -1 | sed 's/.*versionCode = \([0-9]*\).*/\1/')
NEW_VERSION_CODE=$((CURRENT_VERSION_CODE + 1))
echo "Android versionCode: $CURRENT_VERSION_CODE -> $NEW_VERSION_CODE"
echo ""

# 确认
read -p "确认发版 v$NEW_VERSION? (y/n) " -n 1 -r
echo ""
if [[ ! $REPLY =~ ^[Yy]$ ]]; then
  echo "已取消"
  exit 0
fi

echo ""
echo "=== 1/6 更新 package.json ==="
sed -i '' "s/\"version\": \"$CURRENT_VERSION\"/\"version\": \"$NEW_VERSION\"/" electron-app/package.json
echo "  electron-app/package.json ✓"

echo ""
echo "=== 2/6 更新 Android 版本号 ==="
sed -i '' "s/versionCode = $CURRENT_VERSION_CODE/versionCode = $NEW_VERSION_CODE/" android-app/app/build.gradle.kts
sed -i '' "s/versionName = \"$CURRENT_VERSION\"/versionName = \"$NEW_VERSION\"/" android-app/app/build.gradle.kts
echo "  android-app/app/build.gradle.kts (versionCode=$NEW_VERSION_CODE, versionName=$NEW_VERSION) ✓"

echo ""
echo "=== 3/6 更新 version.json ==="
cat > website/version.json << EOF
{
  "version": "$NEW_VERSION",
  "releaseDate": "$(date +%Y-%m-%d)",
  "downloadUrl": {
    "mac": "https://zzzsweet.com/ZzzSweet-$NEW_VERSION-arm64.dmg",
    "win": "https://zzzsweet.com/ZzzSweet.Setup.$NEW_VERSION.exe",
    "android": "https://zzzsweet.com/ZzzSweet-$NEW_VERSION.apk"
  },
  "android": {
    "versionCode": $NEW_VERSION_CODE,
    "versionName": "$NEW_VERSION",
    "downloadUrl": "https://zzzsweet.com/ZzzSweet-$NEW_VERSION.apk",
    "minSdkVersion": 26
  },
  "releaseNotes": ""
}
EOF
echo "  website/version.json ✓"

echo ""
echo "=== 4/6 更新 HTML 下载链接 ==="
# macOS DMG
sed -i '' "s/ZzzSweet-$CURRENT_VERSION-arm64\.dmg/ZzzSweet-$NEW_VERSION-arm64.dmg/g" website/index.html
sed -i '' "s/ZzzSweet-$CURRENT_VERSION\.dmg/ZzzSweet-$NEW_VERSION.dmg/g" website/index.html
sed -i '' "s/ZzzSweet-$CURRENT_VERSION-arm64\.dmg/ZzzSweet-$NEW_VERSION-arm64.dmg/g" website/index-en.html
sed -i '' "s/ZzzSweet-$CURRENT_VERSION\.dmg/ZzzSweet-$NEW_VERSION.dmg/g" website/index-en.html
# Windows EXE
sed -i '' "s/ZzzSweet.Setup.$CURRENT_VERSION.exe/ZzzSweet.Setup.$NEW_VERSION.exe/g" website/index.html
sed -i '' "s/ZzzSweet.Setup.$CURRENT_VERSION.exe/ZzzSweet.Setup.$NEW_VERSION.exe/g" website/index-en.html
# Android APK
sed -i '' "s/ZzzSweet-$CURRENT_VERSION\.apk/ZzzSweet-$NEW_VERSION.apk/g" website/index.html
sed -i '' "s/ZzzSweet-$CURRENT_VERSION\.apk/ZzzSweet-$NEW_VERSION.apk/g" website/index-en.html
# 验证替换是否成功
if ! grep -q "ZzzSweet-$NEW_VERSION-arm64.dmg" website/index.html; then
  echo "错误：index.html 中的下载链接未更新成功"
  exit 1
fi
if ! grep -q "ZzzSweet-$NEW_VERSION-arm64.dmg" website/index-en.html; then
  echo "错误：index-en.html 中的下载链接未更新成功"
  exit 1
fi
echo "  website/index.html ✓"
echo "  website/index-en.html ✓"

echo ""
echo "=== 5/6 Git commit + tag ==="
git add electron-app/package.json android-app/app/build.gradle.kts website/version.json website/index.html website/index-en.html
git commit -m "release: v$NEW_VERSION"
git tag "v$NEW_VERSION"
echo "  commit + tag v$NEW_VERSION ✓"

echo ""
echo "=== 6/6 推送到 GitHub ==="
git push origin main
git push origin "v$NEW_VERSION"
echo "  push ✓"

echo ""
echo "==============================="
echo "发版完成! v$NEW_VERSION"
echo ""
echo "GitHub Actions 将自动完成:"
echo "  1. 构建签名版 DMG（macOS）+ EXE（Windows）+ AppImage（Linux）"
echo "  2. 构建签名版 APK（Android）"
echo "  3. 创建 GitHub Release 草稿"
echo "  4. 上传所有安装包 + 部署网站文件到服务器"
echo ""
echo "完成后去 GitHub Releases 页面确认并发布即可"
echo "==============================="
