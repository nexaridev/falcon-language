param([string]$LoaderVersion = '0.20.1')
$ErrorActionPreference = 'Stop'
$root = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '../..'))
. (Join-Path $root 'scripts/java.ps1')
$compiler = Find-FalconJava -Compiler
$jdk = Split-Path (Split-Path $compiler)
$null = & (Join-Path $root 'build.ps1')
$build = Join-Path $root 'build/fabric'
$classes = Join-Path $build 'classes'
New-Item -ItemType Directory -Path $classes -Force | Out-Null
$loader = Join-Path $build "fabric-loader-$LoaderVersion.jar"
if (!(Test-Path -LiteralPath $loader)) {
    Invoke-WebRequest -Uri "https://maven.fabricmc.net/net/fabricmc/fabric-loader/$LoaderVersion/fabric-loader-$LoaderVersion.jar" -OutFile $loader
}
$sources = @(Get-ChildItem -LiteralPath (Join-Path $PSScriptRoot 'src/main/java/falcon/fabric') -Filter '*.java' | ForEach-Object FullName)
& $compiler --release 17 -encoding UTF-8 -cp "$loader;$(Join-Path $root 'build/classes')" -d $classes @sources
if ($LASTEXITCODE -ne 0) { throw 'Fabric adapter compilation failed.' }
# Package only Falcon classes and standard sources; omit the CLI's bundled SQLite driver.
Copy-Item -LiteralPath (Join-Path $root 'build/classes/falcon') -Destination $classes -Recurse -Force
Copy-Item -LiteralPath (Join-Path $root 'stdlib') -Destination $classes -Recurse -Force
Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'src/main/resources/fabric.mod.json') -Destination $classes -Force
Copy-Item -LiteralPath (Join-Path $root 'LICENSE') -Destination $classes -Force
$adapter = Join-Path $build 'fabric-language-falcon-0.2.0.jar'
& (Join-Path $jdk 'bin/jar.exe') --create --file $adapter -C $classes .
if ($LASTEXITCODE -ne 0) { throw 'Fabric adapter packaging failed.' }
$example = Join-Path $build 'falcon-example-0.1.0.jar'
& (Join-Path $jdk 'bin/jar.exe') --create --file $example -C (Join-Path $PSScriptRoot 'example') .
if ($LASTEXITCODE -ne 0) { throw 'Example mod packaging failed.' }
Write-Host "Built $adapter"
Write-Host "Built $example"
