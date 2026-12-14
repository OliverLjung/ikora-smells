*** Settings ***
Library    String
Library    Collections
Resource    data/relay.resource
*** Test Cases ***
Example
    ${parts}    Evaluate    ["tool", ".py"]
    ${filename}    Evaluate    "".join($parts)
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
