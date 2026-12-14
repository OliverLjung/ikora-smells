*** Settings ***
Library          Collections
Library          stub_lib.py

*** Keywords ***
Call Per Color
    [Arguments]    ${opts}
    FOR    ${color}    IN    Red    Blue
        ${v}    Evaluate    $opts.get('${color}', '')
        Run Keyword    Step ${color}    ${v}
    END

Call First Name From Table
    Run Keyword    ${NAMES_TABLE}[0]

Import One Of Two Tables
    ${flag}    Stub Flag
    IF    ${flag}
        Import Variables    ${CURDIR}/table.yaml
    ELSE
        Import Variables    ${CURDIR}/other.yaml
    END

Step Red
    [Arguments]    @{a}    &{k}
    No Operation

Step Blue
    [Arguments]    @{a}    &{k}
    No Operation

Step Green
    [Arguments]    @{a}    &{k}
    No Operation
