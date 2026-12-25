{
    "version": "{{projectVersion}}",
    "description": "{{projectDescription}}",
    "homepage": "{{projectLinkHomepage}}",
    "license": "{{projectLicense}}",
    "suggest": {
        "git": "git"
    },
    "architecture": {
        "64bit": {
            "url": "{{distributionUrl}}",
            "hash": "sha256:{{distributionChecksumSha256}}",
            "extract_dir": "{{distributionArtifactRootEntryName}}"
        }
    },
    "bin": "bin\\gh-luna.exe",
    "checkver": "github",
    "autoupdate": {
        "architecture": {
            "64bit": {
                "url": "{{scoopAutoupdateUrl}}",
                "extract_dir": "{{scoopAutoupdateExtractDir}}"
            }
        },
        "hash": {
            "url": "$baseurl/SHA256SUMS"
        }
    }
}
