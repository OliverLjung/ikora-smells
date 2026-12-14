*** Settings ***
Library    String

*** Test Cases ***
List Slice Variable Step
    @{targets}    Create List    Actual Keyword    Wrong Keyword    Actual Keyword
    VAR    ${step}    ${2}
    FOR    ${target}    IN    @{targets}[::${step}]
        Run Keyword    ${target}
    END

List Slice Negative Step
    @{targets}    Create List    Actual Keyword    Wrong Keyword
    FOR    ${target}    IN    @{targets}[-2::-1]
        Run Keyword    ${target}
    END

List Slice Positive Step
    @{targets}    Create List    Actual Keyword    Wrong Keyword    Actual Keyword
    FOR    ${target}    IN    @{targets}[::2]
        Run Keyword    ${target}
    END

List Slice Literal Control
    @{targets}    Create List    Actual Keyword    Wrong Keyword    Actual Keyword
    FOR    ${target}    IN    @{targets}[0:1]
        Run Keyword    ${target}
    END

Evaluate Slice Object
    ${target}    Evaluate    'Actual Keyword'[slice(None)]
    Run Keyword    ${target}

String Fetch Between
    ${target}    Fetch From Left    Actual Keyword|Wrong Keyword    |
    Run Keyword    ${target}

*** Keywords ***
Actual Keyword
    No Operation
Wrong Keyword
    Fail    The wrong target was selected.

