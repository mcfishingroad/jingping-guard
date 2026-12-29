# Generates legacy mipmap PNG launcher icons (API 23-25 and launchers that
# ignore adaptive icons). Requires Windows PowerShell / .NET System.Drawing.
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Drawing

$root = Split-Path -Parent $PSScriptRoot
$res = Join-Path $root 'app\src\main\res'
$sizes = @{ 'mdpi' = 48; 'hdpi' = 72; 'xhdpi' = 96; 'xxhdpi' = 144; 'xxxhdpi' = 192 }

function New-Icon([int]$n, [bool]$round) {
    $bmp = New-Object System.Drawing.Bitmap($n, $n, [System.Drawing.Imaging.PixelFormat]::Format32bppArgb)
    $g = [System.Drawing.Graphics]::FromImage($bmp)
    $g.SmoothingMode = [System.Drawing.Drawing2D.SmoothingMode]::AntiAlias
    $g.PixelOffsetMode = [System.Drawing.Drawing2D.PixelOffsetMode]::HighQuality
    $g.Clear([System.Drawing.Color]::Transparent)

    $bg = New-Object System.Drawing.Drawing2D.LinearGradientBrush(
        (New-Object System.Drawing.Point(0, 0)),
        (New-Object System.Drawing.Point($n, $n)),
        [System.Drawing.ColorTranslator]::FromHtml('#1C8A63'),
        [System.Drawing.ColorTranslator]::FromHtml('#0B4C39'))
    if ($round) {
        $g.FillEllipse($bg, 0, 0, $n - 1, $n - 1)
    } else {
        $r = [single]($n * 0.23)
        $path = New-Object System.Drawing.Drawing2D.GraphicsPath
        $d = [single]($r * 2)
        $path.AddArc(0, 0, $d, $d, 180, 90)
        $path.AddArc($n - $d, 0, $d, $d, 270, 90)
        $path.AddArc($n - $d, $n - $d, $d, $d, 0, 90)
        $path.AddArc(0, $n - $d, $d, $d, 90, 90)
        $path.CloseFigure()
        $g.FillPath($bg, $path)
        $path.Dispose()
    }

    $w = [single]$n
    $h = [single]$n
    $shield = New-Object System.Drawing.Drawing2D.GraphicsPath
    $shield.AddLine([single](0.50 * $w), [single](0.18 * $h), [single](0.25 * $w), [single](0.29 * $h))
    $shield.AddLine([single](0.25 * $w), [single](0.29 * $h), [single](0.25 * $w), [single](0.52 * $h))
    $shield.AddBezier([single](0.25 * $w), [single](0.52 * $h), [single](0.25 * $w), [single](0.67 * $h), [single](0.36 * $w), [single](0.78 * $h), [single](0.50 * $w), [single](0.83 * $h))
    $shield.AddBezier([single](0.50 * $w), [single](0.83 * $h), [single](0.64 * $w), [single](0.78 * $h), [single](0.75 * $w), [single](0.67 * $h), [single](0.75 * $w), [single](0.52 * $h))
    $shield.AddLine([single](0.75 * $w), [single](0.52 * $h), [single](0.75 * $w), [single](0.29 * $h))
    $shield.CloseFigure()
    $g.FillPath([System.Drawing.Brushes]::White, $shield)
    $shield.Dispose()

    $pen = New-Object System.Drawing.Pen([System.Drawing.ColorTranslator]::FromHtml('#0C5540'), [single]($n * 0.075))
    $pen.StartCap = [System.Drawing.Drawing2D.LineCap]::Round
    $pen.EndCap = [System.Drawing.Drawing2D.LineCap]::Round
    $pen.LineJoin = [System.Drawing.Drawing2D.LineJoin]::Round
    $pts = @(
        (New-Object System.Drawing.PointF([single](0.37 * $w), [single](0.52 * $h))),
        (New-Object System.Drawing.PointF([single](0.47 * $w), [single](0.62 * $h))),
        (New-Object System.Drawing.PointF([single](0.65 * $w), [single](0.42 * $h)))
    )
    $g.DrawLines($pen, $pts)

    $pen.Dispose()
    $bg.Dispose()
    $g.Dispose()
    return $bmp
}

foreach ($key in $sizes.Keys) {
    $n = $sizes[$key]
    $dir = Join-Path $res ("mipmap-$key")
    New-Item -ItemType Directory -Force -Path $dir | Out-Null
    foreach ($round in @($false, $true)) {
        $bmp = New-Icon $n $round
        $name = if ($round) { 'ic_launcher_round.png' } else { 'ic_launcher.png' }
        $out = Join-Path $dir $name
        $bmp.Save($out, [System.Drawing.Imaging.ImageFormat]::Png)
        $bmp.Dispose()
    }
}
Write-Host 'Launcher icons generated.'
