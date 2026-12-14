*** Settings ***
Library    String
*** Test Cases ***
Budget
    ${target}    Set Variable    Actual Keyword
    FOR    ${a}    IN RANGE    32
        FOR    ${b}    IN RANGE    32
            ${x}    Call Method    sample    upper
            ${x}    Call Method    sample    upper
            ${x}    Call Method    sample    upper
            ${x}    Call Method    sample    upper
            ${x}    Call Method    sample    upper
            ${x}    Call Method    sample    upper
            ${x}    Call Method    sample    upper
            ${x}    Call Method    sample    upper
            ${x}    Call Method    sample    upper
            ${x}    Call Method    sample    upper
            ${x}    Call Method    sample    upper
            ${x}    Call Method    sample    upper
            ${x}    Call Method    sample    upper
            ${x}    Call Method    sample    upper
            ${x}    Call Method    sample    upper
            ${x}    Call Method    sample    upper
            ${x}    Call Method    sample    upper
            ${x}    Call Method    sample    upper
            ${x}    Call Method    sample    upper
            ${x}    Call Method    sample    upper
            ${x}    Call Method    sample    upper
            ${x}    Call Method    sample    upper
            ${x}    Call Method    sample    upper
            ${x}    Call Method    sample    upper
            Run Keyword    ${target}
        END
    END
*** Keywords ***
Actual Keyword
    No Operation
