# Publishing checklist

This package assumes the GitHub repository will be named:

`kulfsson/hubitat-aqara-roller-shade-e1`

If you choose another repository name, replace the repository name in the
driver `importUrl`, README, `packageManifest.json`, `repository.json`, and
community-post draft before publishing.

## 1. Create the GitHub repository

Create a **public** repository named:

`hubitat-aqara-roller-shade-e1`

Suggested GitHub description:

> Hubitat driver for the Aqara Roller Shade Driver E1 (lumi.curtain.acn002), with percentage control, battery reporting and physical-button position synchronization.

Do not let GitHub generate a README or license if you plan to upload this
prepared package as-is; those files are already included.

## 2. Upload these files preserving the structure

```
hubitat-aqara-roller-shade-e1/
├── README.md
├── CHANGELOG.md
├── LICENSE
├── packageManifest.json
├── repository.json
├── COMMUNITY_POST.md
└── drivers/
    └── aqara-roller-shade-e1.groovy
```

Commit to the `main` branch.

## 3. Test the raw driver URL

After the commit, this URL should display the Groovy source:

`https://raw.githubusercontent.com/kulfsson/hubitat-aqara-roller-shade-e1/main/drivers/aqara-roller-shade-e1.groovy`

In Hubitat, use **Import** from the driver editor once to verify the embedded
`importUrl`.

## 4. Create GitHub release v0.3.0

Tag: `v0.3.0`

Suggested title:

`Aqara Roller Shade Driver E1 v0.3.0`

Suggested release text:

> Initial public release of the dedicated Hubitat driver for the Aqara Roller
> Shade Driver E1 (`lumi.curtain.acn002`). Supports Open/Close/Stop,
> percentage positioning, battery, charging, calibration status, motor speed,
> reverse direction, and synchronization after physical-button operation.

## 5. Hubitat Community

Use `COMMUNITY_POST.md` as a starting point for a post in the Hubitat
Community **Custom Drivers** area.

After posting, you can add the community discussion URL to future HPM metadata
if desired.

## 6. HPM testing

HPM supports a package manifest plus a repository file. The included JSON
files follow the documented HPM structure.

Before requesting inclusion in the HPM community catalog, test installation
using **Hubitat Package Manager → Install → From a URL**:

`https://raw.githubusercontent.com/kulfsson/hubitat-aqara-roller-shade-e1/main/packageManifest.json`

For a custom repository test, add:

`https://raw.githubusercontent.com/kulfsson/hubitat-aqara-roller-shade-e1/main/repository.json`

Once external users have tested the driver, you can submit your repository to
the HubitatCommunity package-repositories project.
