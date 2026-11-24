# Draw DataHub app icon programmatically (deterministic fallback for image gen)
Add-Type -AssemblyName System.Drawing

$size = 1024
$bmp = New-Object System.Drawing.Bitmap($size, $size)
$g = [System.Drawing.Graphics]::FromImage($bmp)
$g.SmoothingMode = [System.Drawing.Drawing2D.SmoothingMode]::AntiAlias
$g.InterpolationMode = [System.Drawing.Drawing2D.InterpolationMode]::HighQualityBicubic
$g.Clear([System.Drawing.Color]::Transparent)

function RoundRect([float]$x, [float]$y, [float]$w, [float]$h, [float]$r) {
    $p = New-Object System.Drawing.Drawing2D.GraphicsPath
    $p.AddArc($x, $y, $r * 2, $r * 2, 180, 90)
    $p.AddArc($x + $w - $r * 2, $y, $r * 2, $r * 2, 270, 90)
    $p.AddArc($x + $w - $r * 2, $y + $h - $r * 2, $r * 2, $r * 2, 0, 90)
    $p.AddArc($x, $y + $h - $r * 2, $r * 2, $r * 2, 90, 90)
    $p.CloseFigure()
    return $p
}

# background: rounded square with blue-indigo gradient
$bg = RoundRect 0 0 1024 1024 200
$brush = New-Object System.Drawing.Drawing2D.LinearGradientBrush(
    (New-Object System.Drawing.Point(0, 0)), (New-Object System.Drawing.Point(1024, 1024)),
    [System.Drawing.Color]::FromArgb(255, 22, 119, 255), [System.Drawing.Color]::FromArgb(255, 79, 70, 229))
$g.FillPath($brush, $bg)

$white = New-Object System.Drawing.SolidBrush([System.Drawing.Color]::White)
$blue = New-Object System.Drawing.SolidBrush([System.Drawing.Color]::FromArgb(255, 38, 100, 235))

# database cylinder (main symbol, upper-left)
$cx = 430; $top = 220; $w = 420; $eh = 130; $bodyH = 330
$g.FillEllipse($white, $cx - $w / 2, $top, $w, $eh)
$g.FillRectangle($white, $cx - $w / 2, $top + $eh / 2, $w, $bodyH)
$g.FillEllipse($white, $cx - $w / 2, $top + $bodyH, $w, $eh)
$g.FillRectangle($blue, $cx - $w / 2, $top + $eh / 2 + 105, $w, 26)
$g.FillRectangle($blue, $cx - $w / 2, $top + $eh / 2 + 215, $w, 26)

# 2x2 table grid accent (bottom-right, semi-transparent white)
$semi = New-Object System.Drawing.SolidBrush([System.Drawing.Color]::FromArgb(235, 255, 255, 255))
$gx = 600; $gy = 600; $cs = 130; $gap = 40
foreach ($i in 0..1) {
    foreach ($j in 0..1) {
        $px = $gx + $j * ($cs + $gap)
        $py = $gy + $i * ($cs + $gap)
        $p = RoundRect $px $py $cs $cs 30
        $g.FillPath($semi, $p)
    }
}

$g.Dispose()
$out = Join-Path $PSScriptRoot "..\frontend\build-tools"
New-Item -ItemType Directory -Force -Path $out | Out-Null
$bmp.Save((Join-Path $out "icon-1024.png"), [System.Drawing.Imaging.ImageFormat]::Png)

# multi-size rescale
foreach ($s in @(256, 128, 64, 48, 32, 16)) {
    $small = New-Object System.Drawing.Bitmap($s, $s)
    $sg = [System.Drawing.Graphics]::FromImage($small)
    $sg.InterpolationMode = [System.Drawing.Drawing2D.InterpolationMode]::HighQualityBicubic
    $sg.DrawImage($bmp, 0, 0, $s, $s)
    $sg.Dispose()
    $small.Save((Join-Path $out "icon-$s.png"), [System.Drawing.Imaging.ImageFormat]::Png)
    $small.Dispose()
}
$bmp.Dispose()
Write-Host "icon pngs generated"