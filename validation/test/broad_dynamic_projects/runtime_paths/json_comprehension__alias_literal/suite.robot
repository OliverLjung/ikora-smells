*** Settings ***
Library    String
Library    Collections
Resource    data/relay.resource
*** Test Cases ***
Example
    ${filename}    Evaluate    [x["file"] for x in $CONFIG["items"] if x["role"] == "main"][0]
    Import Library    ${CURDIR}/lib/${filename}    AS    Service
    ${result}    Service.Launch Action
    Should Be Equal    ${result}    ok
*** Keywords ***
Build Filename
    [Arguments]    ${name}    ${extension}
    RETURN    ${name}.${extension}
Choose Filename
    [Arguments]    ${n}
    IF    $n == 1
        RETURN    tool.py
    END
    RETURN    missing.py
