*** Settings ***
Library    String
*** Test Cases ***
Budget
    ${target}    Set Variable    Actual Keyword
    FOR    ${a}    IN RANGE    32
        FOR    ${b}    IN RANGE    32
            ${s}    ${x}    Run Keyword And Ignore Error    Set Variable    sample
            ${s}    ${x}    Run Keyword And Ignore Error    Set Variable    sample
            ${s}    ${x}    Run Keyword And Ignore Error    Set Variable    sample
            ${s}    ${x}    Run Keyword And Ignore Error    Set Variable    sample
            ${s}    ${x}    Run Keyword And Ignore Error    Set Variable    sample
            ${s}    ${x}    Run Keyword And Ignore Error    Set Variable    sample
            ${s}    ${x}    Run Keyword And Ignore Error    Set Variable    sample
            ${s}    ${x}    Run Keyword And Ignore Error    Set Variable    sample
            ${s}    ${x}    Run Keyword And Ignore Error    Set Variable    sample
            ${s}    ${x}    Run Keyword And Ignore Error    Set Variable    sample
            ${s}    ${x}    Run Keyword And Ignore Error    Set Variable    sample
            ${s}    ${x}    Run Keyword And Ignore Error    Set Variable    sample
            ${s}    ${x}    Run Keyword And Ignore Error    Set Variable    sample
            ${s}    ${x}    Run Keyword And Ignore Error    Set Variable    sample
            ${s}    ${x}    Run Keyword And Ignore Error    Set Variable    sample
            ${s}    ${x}    Run Keyword And Ignore Error    Set Variable    sample
            ${s}    ${x}    Run Keyword And Ignore Error    Set Variable    sample
            ${s}    ${x}    Run Keyword And Ignore Error    Set Variable    sample
            ${s}    ${x}    Run Keyword And Ignore Error    Set Variable    sample
            ${s}    ${x}    Run Keyword And Ignore Error    Set Variable    sample
            ${s}    ${x}    Run Keyword And Ignore Error    Set Variable    sample
            ${s}    ${x}    Run Keyword And Ignore Error    Set Variable    sample
            ${s}    ${x}    Run Keyword And Ignore Error    Set Variable    sample
            ${s}    ${x}    Run Keyword And Ignore Error    Set Variable    sample
            Run Keyword    ${target}
        END
    END
*** Keywords ***
Actual Keyword
    No Operation
