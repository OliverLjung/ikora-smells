*** Settings ***
Library    String
*** Test Cases ***
Budget
    ${target}    Set Variable    Actual Keyword
    FOR    ${a}    IN RANGE    32
        FOR    ${b}    IN RANGE    32
            ${x}    Convert To Upper Case    sample
            ${x}    Convert To Upper Case    sample
            ${x}    Convert To Upper Case    sample
            ${x}    Convert To Upper Case    sample
            ${x}    Convert To Upper Case    sample
            ${x}    Convert To Upper Case    sample
            ${x}    Convert To Upper Case    sample
            ${x}    Convert To Upper Case    sample
            ${x}    Convert To Upper Case    sample
            ${x}    Convert To Upper Case    sample
            ${x}    Convert To Upper Case    sample
            ${x}    Convert To Upper Case    sample
            ${x}    Convert To Upper Case    sample
            ${x}    Convert To Upper Case    sample
            ${x}    Convert To Upper Case    sample
            ${x}    Convert To Upper Case    sample
            ${x}    Convert To Upper Case    sample
            ${x}    Convert To Upper Case    sample
            ${x}    Convert To Upper Case    sample
            ${x}    Convert To Upper Case    sample
            ${x}    Convert To Upper Case    sample
            ${x}    Convert To Upper Case    sample
            ${x}    Convert To Upper Case    sample
            ${x}    Convert To Upper Case    sample
            Run Keyword    ${target}
        END
    END
*** Keywords ***
Actual Keyword
    No Operation
