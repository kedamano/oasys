# 批量移除所有Java文件的BOM字符
$projectRoot = "D:\work\项目\oasys\src\main\java"

Write-Host "开始扫描并移除BOM字符..." -ForegroundColor Green

$count = 0
Get-ChildItem -Path $projectRoot -Filter "*.java" -Recurse | ForEach-Object {
    $file = $_.FullName
    try {
        # 读取文件内容
        $content = Get-Content $file -Raw
        
        # 检查是否有BOM
        if ($content -ne $null -and $content.Length -gt 0) {
            $bytes = [System.IO.File]::ReadAllBytes($file)
            if ($bytes.Length -ge 3 -and $bytes[0] -eq 0xEF -and $bytes[1] -eq 0xBB -and $bytes[2] -eq 0xBF) {
                # 有BOM，重新保存为无BOM的UTF-8
                $utf8NoBom = New-Object System.Text.UTF8Encoding $false
                $text = Get-Content $file -Raw
                [System.IO.File]::WriteAllText($file, $text, $utf8NoBom)
                Write-Host "已修复: $($_.Name)" -ForegroundColor Yellow
                $count++
            }
        }
    }
    catch {
        Write-Host "处理失败: $file - $_" -ForegroundColor Red
    }
}

Write-Host "`n完成！共修复 $count 个文件" -ForegroundColor Green
Write-Host "按任意键退出..." -ForegroundColor Cyan
$null = $Host.UI.RawUI.ReadKey("NoEcho,IncludeKeyDown")
