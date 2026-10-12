param(
    [Parameter(Mandatory = $true)]
    [ValidateSet('login', 'inventory', 'interfaces', 'patterns', 'expanded', 'crafting', 'chain')]
    [string]$Name,
    [string]$PromptFile = 'docs/design/ae-web-v2-prompts.json',
    [string]$OutputDirectory = 'output/imagegen/ae-web-v2',
    [string]$Size = '1536x1024'
)

$ErrorActionPreference = 'Stop'
$imageApiKey = [Environment]::GetEnvironmentVariable('GptImage', 'Process')
if (-not $imageApiKey) { $imageApiKey = [Environment]::GetEnvironmentVariable('GptImage', 'User') }
if (-not $imageApiKey) { $imageApiKey = [Environment]::GetEnvironmentVariable('GptImage', 'Machine') }
if (-not $imageApiKey) { throw 'GptImage environment variable is missing' }

$imagePrompts = Get-Content -LiteralPath $PromptFile -Raw | ConvertFrom-Json
$imagePrompt = $imagePrompts.$Name
if (-not $imagePrompt) { throw "Prompt is missing for $Name" }
$imageRequest = @{
    model = 'gpt-image-2'
    prompt = $imagePrompt
    size = $Size
    n = 1
    response_format = 'b64_json'
} | ConvertTo-Json

$imageOutputPath = Join-Path $OutputDirectory "$Name.png"
if (Test-Path -LiteralPath $imageOutputPath) { throw "Output already exists: $imageOutputPath" }
New-Item -ItemType Directory -Path $OutputDirectory -Force | Out-Null
New-Item -ItemType Directory -Path '.gradle/imagegen-responses/ae-web-v2' -Force | Out-Null
Write-Output "Generating $Name ($Size) using gpt-image-2"

# Use the exact custom REST API selected by the user. The response is persisted before
# writing/downloading so a local output failure does not require another paid generation.
# Do not log the key or headers. Do not automatically repeat paid generation requests.
try {
    $imageResult = Invoke-RestMethod -Uri 'https://fushengyunsuan.cn/v1/images/generations' `
        -Method Post -Headers @{ Authorization = "Bearer $imageApiKey" } `
        -ContentType 'application/json' -Body ([Text.Encoding]::UTF8.GetBytes($imageRequest)) `
        -TimeoutSec 600
} catch {
    $imageStatus = if ($_.Exception.Response) { [int]$_.Exception.Response.StatusCode } else { 'network' }
    throw "Image generation failed for $Name (status $imageStatus); no automatic retry was made."
} finally {
    $imageApiKey = $null
}

$imageResult | ConvertTo-Json -Depth 10 | Set-Content `
    -LiteralPath ".gradle/imagegen-responses/ae-web-v2/$Name.json" -Encoding utf8
if ($imageResult.data[0].b64_json) {
    [IO.File]::WriteAllBytes(
        [IO.Path]::GetFullPath($imageOutputPath),
        [Convert]::FromBase64String($imageResult.data[0].b64_json)
    )
} elseif ($imageResult.data[0].url) {
    Invoke-WebRequest -Uri $imageResult.data[0].url -OutFile $imageOutputPath -TimeoutSec 120
} else {
    throw "Image API returned no image for $Name; saved response is available locally."
}
Write-Output "Generated $imageOutputPath"
