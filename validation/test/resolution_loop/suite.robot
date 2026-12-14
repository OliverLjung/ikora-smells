*** Settings ***
Library          Collections

*** Test Cases ***
W02 Name Parts Known At Start Used In A Loop After A Wrapped Call
    ${base}    Set Variable    .
    ${tool}    Set Variable    tool.sh
    ${items}    Create List    a    b
    FOR    ${item}    IN    @{items}
        ${ok}    Run Keyword And Return Status    Copy Item    ${item}
        Run Keyword And Return Status    ${base}/${tool}    ${item}
    END

W02a Name Parts Known At Start Used In A Loop After A Direct Call
    ${base}    Set Variable    .
    ${tool}    Set Variable    tool.sh
    FOR    ${item}    IN    a    b
        Copy Item    ${item}
        Run Keyword And Ignore Error    ${base}/${tool}    ${item}
    END

W02b Name Parts Known At Start Used In A Range Loop Branch After A Wrapped Call
    ${base}    Set Variable    .
    ${tool}    Set Variable    tool.sh
    FOR    ${n}    IN RANGE    2
        ${ok}    Run Keyword And Return Status    Copy Item    ${n}
        IF    not ${ok}
            Run Keyword And Return Status    ${base}/${tool}
        END
    END

*** Keywords ***
Copy Item
    [Arguments]    ${item}
    Should Not Contain    ${item}    q
