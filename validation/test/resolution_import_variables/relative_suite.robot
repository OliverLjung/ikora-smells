*** Settings ***
Variables        data/names.yaml

*** Test Cases ***
VR01 Name From A Variable File Imported By A Relative Path
    Run Keyword    ${NAME_A}

VR02 Path Shaped Target From Two Values Of A Variable File Imported By A Relative Path
    Run Keyword    ${DIR}/${SCRIPT}

*** Keywords ***
Probe Red
    No Operation
