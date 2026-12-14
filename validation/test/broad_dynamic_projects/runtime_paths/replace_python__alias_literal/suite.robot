*** Settings ***
Library    String
Library    Collections
Resource    data/relay.resource
*** Test Cases ***
Example
    ${filename}    Evaluate    $LIBNAME.replace("tool", "tool")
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
