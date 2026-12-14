*** Settings ***
Library    String
Variables    variables.py
Variables    data.json
Resource    helper.resource

*** Test Cases ***
Resource nested computed target
    Dispatch Titled    target one

Resource dictionary method
    Dispatch Dictionary Method

Resource inline expression
    Dispatch Inline Expression

Python variables computed method
    ${x}    Evaluate    $FROM_PY.upper()
    Run Keyword    ${x}

JSON variables computed method
    ${x}    Evaluate    $CONFIG.routes.first.upper()
    Run Keyword    ${x}

Template computed call
    [Template]    Dispatch Titled
    target one

Test setup computed dispatch
    [Setup]    Dispatch Titled    target one
    No Operation

Try computed dispatch
    TRY
        ${x}    Evaluate    "target one".title()
        Run Keyword    ${x}
    FINALLY
        No Operation
    END

For computed dispatch
    FOR    ${word}    IN    target one
        ${x}    Evaluate    $word.title()
        Run Keyword    ${x}
    END

If computed dispatch
    IF    True
        ${x}    Evaluate    "target one".title()
        Run Keyword    ${x}
    END

Wrapper computed dispatch
    ${x}    Evaluate    "target one".title()
    Run Keyword And Ignore Error    ${x}

Named forwarding computed
    Forward Target    target=Target One

Embedded call through string
    ${x}    Evaluate    "add 12 items".title()
    Run Keyword    ${x}

*** Keywords ***
Target One
    No Operation
Add ${number:\d+} Items
    No Operation
Forward Target
    [Arguments]    ${target}
    ${x}    Evaluate    $target.upper()
    Run Keyword    ${x}
