*** Settings ***
Resource         helpers.resource
Suite Setup      Import Variables    ${CURDIR}/table.yaml

*** Test Cases ***
N02 Names From Variable File Imported In Suite Setup
    FOR    ${name}    IN    @{NAMES_TABLE}
        Run Keyword    ${name}
    END

N02a Names From Variable File Imported In Test Body Used In Called Keyword
    Import Variables    ${CURDIR}/other.yaml
    Call First Name From Table
