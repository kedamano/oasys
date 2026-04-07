# 批量替换 PageRequest 构造函数为新 API
$projectRoot = "D:\work\项目\oasys\src\main\java"

Write-Host "开始批量修复 PageRequest API..." -ForegroundColor Green

$count = 0
Get-ChildItem -Path $projectRoot -Filter "*.java" -Recurse | ForEach-Object {
    $file = $_.FullName
    try {
        $content = Get-Content $file -Raw -Encoding UTF8
        $originalContent = $content
        
        # 替换 new PageRequest(page, size) 为 PageRequest.of(page, size)
        $content = $content -replace 'new PageRequest\(page, size\)', 'PageRequest.of(page, size)'
        
        # 替换 new PageRequest(page, size, sort) 为 PageRequest.of(page, size, sort)
        $content = $content -replace 'new PageRequest\(page, size, sort\)', 'PageRequest.of(page, size, sort)'
        
        # 替换 new PageRequest(0, 10) 等数字参数
        $content = $content -replace 'new PageRequest\((\d+), (\d+)\)', 'PageRequest.of($1, $2)'
        
        if ($content -ne $originalContent) {
            Set-Content -Path $file -Value $content -Encoding UTF8 -NoNewline
            Write-Host "已修复: $($_.Name)" -ForegroundColor Yellow
            $count++
        }
    }
    catch {
        Write-Host "处理失败: $file - $_" -ForegroundColor Red
    }
}

Write-Host "`n完成！共修复 $count 个文件" -ForegroundColor Green
Write-Host "按任意键退出..." -ForegroundColor Cyan
$null = $Host.UI.RawUI.ReadKey("NoEcho,IncludeKeyDown")
