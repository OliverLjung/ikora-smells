*** Settings ***
Library          Collections

*** Test Cases ***
N01 Named Argument For A Declared Parameter Before A Collector
    ${steps}    Create List    Step Red    Step Blue
    Run Steps    items=${steps}    extra=1

N01a Named Argument Over A List Of Dictionaries Before A Collector
    ${one}    Create Dictionary    kw=Step Blue
    ${rows}    Create List    ${one}
    Run Rows
    ...    rows=${rows}

N01b Same Value Passed By Position
    ${steps}    Create List    Step Red
    Run Steps    ${steps}    extra=1

*** Keywords ***
Run Steps
    [Arguments]    ${items}    &{options}
    FOR    ${name}    IN    @{items}
        Run Keyword    ${name}
    END

Run Rows
    [Arguments]    ${rows}    &{options}
    FOR    ${row}    IN    @{rows}
        Run Keyword    ${row}[kw]
    END

Step Red
    No Operation

Step Blue
    No Operation
