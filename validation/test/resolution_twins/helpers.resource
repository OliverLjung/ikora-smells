*** Settings ***
Library          Collections
Library          stub_lib.py

*** Keywords ***
Call After Runtime Library Value
    [Arguments]    ${target}
    ${noise}    Stub Text
    Run Keyword    ${target}

Call After Unresolvable Keyword
    [Arguments]    ${target}
    Missing.Helper That Does Not Exist
    Run Keyword    ${target}

Call After Evaluate On Runtime Input
    [Arguments]    ${target}
    ${noise}    Stub Text
    ${upper}    Evaluate    $noise.upper()
    Run Keyword    ${target}

Level Two
    [Arguments]    ${target}
    Level Three    ${target}

Level Three
    [Arguments]    ${target}
    ${noise}    Run Keyword    Stub Text
    Run Keyword    ${target}

Build Name With Method
    [Arguments]    ${raw}
    RETURN    Step ${raw.replace('p_', '')}

Make Bag
    ${entry}    Create Dictionary    target=Step Green
    ${bag}    Create List    ${entry}
    RETURN    ${bag}

Pick Name
    [Arguments]    ${color}
    ${noise}    Get Environment Variable    R13_UNSET    fallback
    RETURN    Step ${color}

Step Red
    [Arguments]    @{a}    &{k}
    No Operation

Step Blue
    [Arguments]    @{a}    &{k}
    No Operation

Step Green
    [Arguments]    @{a}    &{k}
    No Operation
