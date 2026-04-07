# 批量修复 Spring Data JPA 2.0 API 变更
$projectRoot = "D:\work\项目\oasys\src\main\java"

Write-Host "开始批量修复 Spring Data JPA API..." -ForegroundColor Green

$count = 0
Get-ChildItem -Path $projectRoot -Filter "*.java" -Recurse | ForEach-Object {
    $file = $_.FullName
    try {
        $content = Get-Content $file -Raw -Encoding UTF8
        $originalContent = $content
        
        # 修复 .findOne(xxx) -> .findById(xxx).orElse(null)
        # 匹配模式: dao.findOne(variable)
        $content = $content -replace '(\w+)\.findOne\((\w+)\)', '$1.findById($2).orElse(null)'
        
        # 修复 .delete(xxx) where xxx is Long -> .deleteById(xxx)
        $content = $content -replace '(\w+Dao)\.delete\((\w+)\)', '$1.deleteById($2)'
        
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
