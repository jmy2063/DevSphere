$ErrorActionPreference = 'Stop'
& python (Join-Path $PSScriptRoot 'tools/prepare-public-benchmarks.py')
if ($LASTEXITCODE -ne 0) { throw 'Pinned source preparation failed' }
& (Join-Path $PSScriptRoot 'verify-benchmark.ps1')
$publicBuild = Join-Path $PSScriptRoot '.benchmark-build'
& javac --release 17 -encoding UTF-8 -cp $publicBuild -d $publicBuild (Join-Path $PSScriptRoot 'tools/PublicSourceBenchmark.java')
if ($LASTEXITCODE -ne 0) { throw 'Public benchmark compilation failed' }
& java '-Dfile.encoding=UTF-8' -cp $publicBuild PublicSourceBenchmark $PSScriptRoot
if ($LASTEXITCODE -ne 0) { throw 'Public source benchmark failed' }
& javac --release 17 -encoding UTF-8 -cp $publicBuild -d $publicBuild (Join-Path $PSScriptRoot 'tools/ReviewedImpactBenchmark.java')
if ($LASTEXITCODE -ne 0) { throw 'Reviewed impact benchmark compilation failed' }
& java '-Dfile.encoding=UTF-8' -cp $publicBuild ReviewedImpactBenchmark $PSScriptRoot
if ($LASTEXITCODE -ne 0) { throw 'Reviewed impact contract failed' }
& java '-Dfile.encoding=UTF-8' -cp $publicBuild ReviewedImpactBenchmark $PSScriptRoot '--dataset=benchmarks/real-changes' '--output-prefix=real-change'
if ($LASTEXITCODE -ne 0) { throw 'Real change impact contract failed' }
& java '-Dfile.encoding=UTF-8' -cp $publicBuild ReviewedImpactBenchmark $PSScriptRoot '--dataset=benchmarks/real-changes/visit-description' '--output-prefix=visit-description'
if ($LASTEXITCODE -ne 0) { throw 'Visit description impact contract failed' }
