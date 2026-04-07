# 全面修复 Spring Data JPA 2.0 API 变更
$projectRoot = "D:\work\项目\oasys\src\main\java"

Write-Host "开始全面修复 Spring Data JPA 2.0 API..." -ForegroundColor Green
Write-Host ""

$count = 0
Get-ChildItem -Path $projectRoot -Filter "*.java" -Recurse | ForEach-Object {
    $file = $_.FullName
    try {
        $content = Get-Content $file -Raw -Encoding UTF8
        $originalContent = $content
        
        # 1. 修复 .findOne(xxx) -> .findById(xxx).orElse(null)
        $content = $content -replace '(\w+Dao)\.findOne\((\w+)\)', '$1.findById($2).orElse(null)'
        $content = $content -replace '(\w+dao)\.findOne\((\w+)\)', '$1.findById($2).orElse(null)'
        
        # 2. 修复 .delete(entity) -> .deleteById(id) 当参数是实体时
        # 注意：这个需要谨慎，只处理明显的 DAO delete 调用
        $content = $content -replace '(\w+Dao)\.delete\((\w+)\);', '$1.deleteById($2.get' + 'Id());'
        
        # 3. 修复 PageRequest 构造函数
        $content = $content -replace 'new PageRequest\(([^)]+)\)', 'PageRequest.of($1)'
        
        # 4. 修复 Sort 构造函数的新用法（如果需要）
        # $content = $content -replace 'new Sort\(Direction\.(\w+), "(\w+)"\)', 'Sort.by(Direction.$1, "$2")'
        
        if ($content -ne $originalContent) {
            # 确保文件以 UTF-8 无 BOM 保存
            $utf8NoBom = New-Object System.Text.UTF8Encoding $false
            [System.IO.File]::WriteAllText($file, $content, $utf8NoBom)
            Write-Host "✓ 已修复: $($_.Name)" -ForegroundColor Yellow
            $count++
        }
    }
    catch {
        Write-Host "✗ 处理失败: $file" -ForegroundColor Red
        Write-Host "  错误: $_" -ForegroundColor Red
    }
}

Write-Host ""
Write-Host "========================================" -ForegroundColor Cyan
Write-Host "完成！共修复 $count 个文件" -ForegroundColor Green
Write-Host "========================================" -ForegroundColor Cyan
Write-Host ""
Write-Host "提示：请重新编译项目检查是否还有错误" -ForegroundColor Cyan
