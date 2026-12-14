*** Settings ***
Library          Collections
Library          String
Library          stub_lib.py

*** Test Cases ***
A01 Runtime List Expanded After Known Name
    ${name}    Set Variable    Step Red
    ${rest}    Stub Parts
    Run Keyword    ${name}    @{rest}

A02 Evaluate Slice Of Runtime List Expanded After Known Name
    ${parts}    Stub Parts
    ${name}    Set Variable    Step Red
    ${rest}    Evaluate    $parts[1:]
    Run Keyword    ${name}    @{rest}

A03 Runtime Dict Expanded After Known Name
    ${color}    Set Variable    Red
    ${opts}    Stub Options
    Run Keyword    Step ${color}    &{opts}

A04 Runtime Scalar Argument After Known Name
    ${name}    Set Variable    Step Blue
    ${value}    Stub Text
    Run Keyword    ${name}    ${value}

A05 Runtime List Expanded Inside Called Keyword
    Dispatch With Runtime Arguments    Step Red

A06 Runtime List Expanded In Wrapper
    ${name}    Set Variable    Step Blue
    ${rest}    Stub Parts
    ${ok}    Run Keyword And Return Status    ${name}    @{rest}

A07 Runtime List Expanded In Retry Wrapper In Loop
    FOR    ${color}    IN    Red    Blue
        ${rest}    Stub Parts
        Wait Until Keyword Succeeds    2x    1s    Step ${color}    @{rest}
    END

A08 Runtime List Expanded After Literal Name
    ${rest}    Stub Parts
    Run Keyword    Step Red    @{rest}

A09 Known List Expanded After Known Name
    ${name}    Set Variable    Step Red
    ${rest}    Create List    a    b
    Run Keyword    ${name}    @{rest}

A10 Evaluate Slice Of Known List
    ${parts}    Create List    Step Blue    a    b
    ${rest}    Evaluate    $parts[1:]
    Run Keyword    ${parts}[0]    @{rest}

A11 Runtime Value Not Passed To The Call
    ${name}    Set Variable    Step Red
    ${rest}    Stub Parts
    Run Keyword    ${name}

A12 Evaluate With Runtime Value Substituted Into Expression
    ${value}    Stub Text
    ${name}    Set Variable    Step Blue
    ${flag}    Evaluate    '${value}' not in ['N']
    Run Keyword    ${name}    ${flag}

B01 Loop Over List Appended Under Runtime Branch
    ${names}    Create List    Red
    ${flag}    Stub Flag
    IF    ${flag}
        Append To List    ${names}    Blue
    END
    FOR    ${color}    IN    @{names}
        Run Keyword    Step ${color}
    END

B02 Loop Over List Reduced Under Runtime Branch
    ${names}    Create List    Red    Blue
    ${flag}    Stub Flag
    IF    ${flag}
        Remove Values From List    ${names}    Blue
    END
    FOR    ${color}    IN    @{names}
        Run Keyword    Step ${color}
    END

B03 Loop Item Passed To Keyword With Library Calls
    ${names}    Create List    Red
    FOR    ${color}    IN    @{names}
        Use Item With Library Calls    ${color}
        Run Keyword    Step ${color}
    END

B04 Loop Item Kept When Called Keyword Reassigns A Suite Variable
    ${names}    Create List    Blue
    FOR    ${color}    IN    @{names}
        Reassign Suite Level Name Locally
        Run Keyword    Step ${color}
    END

B05 Loop Item Through Catenate In Called Keyword After Library Calls
    ${names}    Create List    Red
    FOR    ${color}    IN    @{names}
        Use Item With Library Calls    ${color}
        Call Step By Catenate    ${color}
    END

C01 Library Keyword With Runtime Argument Erases Known Name
    ${parts}    Stub Parts
    ${name}    Set Variable    Step Red
    ${rest}    Get Slice From List    ${parts}    1
    Run Keyword    ${name}

C02 Unassigned Library Keyword With Runtime Argument
    ${value}    Stub Text
    ${name}    Set Variable    Step Blue
    Stub Action    ${value}
    Run Keyword    ${name}

C03 User Keyword With Runtime Argument
    ${value}    Stub Text
    ${name}    Set Variable    Step Red
    Use Item With Library Calls    ${value}
    Run Keyword    ${name}

C04 If Condition On Runtime Value
    ${flag}    Stub Flag
    ${name}    Set Variable    Step Blue
    IF    ${flag}
        Log    rare
    END
    Run Keyword    ${name}

C05 Loop Item Kept When Keyword Gets Runtime Argument
    ${secret}    Stub Text
    FOR    ${color}    IN    Red    Blue
        Use Item With Library Calls    ${secret}
        Run Keyword    Step ${color}
    END

C06 Known Name Assigned After Runtime Argument Call
    ${parts}    Stub Parts
    ${rest}    Get Slice From List    ${parts}    1
    ${name}    Set Variable    Step Red
    Run Keyword    ${name}

B06 May Appended Loop Item Passed To Catenate Keyword
    ${names}    Create List    Red
    ${flag}    Return Runtime Flag
    IF    ${flag}
        Append To List    ${names}    Blue
    END
    FOR    ${color}    IN    @{names}
        Call Step By Catenate    ${color}
    END

B07 Loop Item Passed With Runtime Argument Then Catenate Keyword
    ${secret}    Return Runtime Flag
    ${names}    Create List    Red
    FOR    ${color}    IN    @{names}
        Login Like Keyword    ${color}    ${secret}
        Call Step By Catenate    ${color}
    END

B08 Two Runtime Branches Append Then Catenate Keyword
    ${secret}    Return Runtime Flag
    ${names}    Create List    Red
    ${flag}    Return Runtime Flag
    IF    ${flag}
        Append To List    ${names}    Blue    Green
    END
    IF    "Up" in "${SHARED_MODE}"
        Append To List    ${names}    Blue
    END
    FOR    ${color}    IN    @{names}
        Login Like Keyword    ${color}    ${secret}
        Call Step By Catenate    ${color}
    END

B08a Two Runtime Branches Append Then Catenate Keyword Without Login
    ${names}    Create List    Red
    ${flag}    Return Runtime Flag
    IF    ${flag}
        Append To List    ${names}    Blue    Green
    END
    IF    "Up" in "${SHARED_MODE}"
        Append To List    ${names}    Blue
    END
    FOR    ${color}    IN    @{names}
        Call Step By Catenate    ${color}
    END

B08b One Runtime Branch Appending Two Then Login And Catenate Keyword
    ${secret}    Return Runtime Flag
    ${names}    Create List    Red
    ${flag}    Return Runtime Flag
    IF    ${flag}
        Append To List    ${names}    Blue    Green
    END
    FOR    ${color}    IN    @{names}
        Login Like Keyword    ${color}    ${secret}
        Call Step By Catenate    ${color}
    END

B08c Two Runtime Branches Append Then Direct Call
    ${names}    Create List    Red
    ${flag}    Return Runtime Flag
    IF    ${flag}
        Append To List    ${names}    Blue    Green
    END
    IF    "Up" in "${SHARED_MODE}"
        Append To List    ${names}    Blue
    END
    FOR    ${color}    IN    @{names}
        Run Keyword    Step ${color}
    END

B08d Two Runtime Branches Append Then Login And Direct Call
    ${secret}    Return Runtime Flag
    ${names}    Create List    Red
    ${flag}    Return Runtime Flag
    IF    ${flag}
        Append To List    ${names}    Blue    Green
    END
    IF    "Up" in "${SHARED_MODE}"
        Append To List    ${names}    Blue
    END
    FOR    ${color}    IN    @{names}
        Login Like Keyword    ${color}    ${secret}
        Run Keyword    Step ${color}
    END

B08e Known Single Item Loop With Login And Catenate Keyword
    ${secret}    Return Runtime Flag
    FOR    ${color}    IN    Red
        Login Like Keyword    ${color}    ${secret}
        Call Step By Catenate    ${color}
    END

H01 Loop Item Kept When Called Keyword Loops Over List With Runtime Item
    ${secret}    Stub Text
    ${mixed}    Create List    a    ${secret}    b
    FOR    ${color}    IN    Red    Blue
        Loop Over Items    ${mixed}
        Run Keyword    Step ${color}
    END

H02 Loop Item Kept When Called Keyword Reassigns Its Own Loop Variable
    ${secret}    Stub Text
    ${mixed}    Create List    a    ${secret}
    FOR    ${color}    IN    Red    Blue
        Loop And Reassign Items    ${mixed}
        Run Keyword    Step ${color}
    END

H03 Loop Item Kept When Called Keyword Loops Over Runtime List
    ${parts}    Stub Parts
    FOR    ${color}    IN    Red    Blue
        Loop Over Items    ${parts}
        Run Keyword    Step ${color}
    END

H04 Known Name Kept When Called Keyword Loops Over List With Runtime Item
    ${secret}    Stub Text
    ${mixed}    Create List    a    ${secret}
    ${name}    Set Variable    Step Green
    Loop And Reassign Items    ${mixed}
    Run Keyword    ${name}

H05 Loop Item Kept When Called Keyword Asserts On Runtime Value In Known Loop
    FOR    ${color}    IN    Red    Blue
        Assert In Known Loop
        Run Keyword    Step ${color}
    END

H06 Loop Item Kept When Called Keyword Calls Library In Runtime Loop
    ${parts}    Stub Parts
    FOR    ${color}    IN    Red    Blue
        Library Call In Runtime Loop    ${parts}
        Run Keyword    Step ${color}
    END

H07 Loop Item Kept When Called Keyword Asserts Without Loop
    FOR    ${color}    IN    Red    Blue
        Assert Without Loop
        Run Keyword    Step ${color}
    END

H08 Loop Item Kept After Direct Assertion On Runtime Value
    ${seen}    Stub Text
    FOR    ${color}    IN    Red    Blue
        Should Not Contain    ${seen}    a
        Run Keyword    Step ${color}
    END

H09 Loop Item Kept When Called Keyword Asserts On Known Values
    FOR    ${color}    IN    Red    Blue
        Assert On Known Values
        Run Keyword    Step ${color}
    END

H10 Known Name Kept After Conditional Fail On Runtime Value
    ${seen}    Stub Text
    ${name}    Set Variable    Step Red
    IF    '${seen}' == 'x'
        Fail    unexpected
    END
    Run Keyword    ${name}

H11 Loop Item Kept After Conditional Fail On Runtime Value
    ${seen}    Stub Text
    FOR    ${color}    IN    Red    Blue
        IF    '${seen}' == 'x'
            Fail    unexpected
        END
        Run Keyword    Step ${color}
    END

H12 Known Name Kept After Assertion On Runtime Value
    ${seen}    Stub Text
    ${name}    Set Variable    Step Blue
    Should Not Contain    ${seen}    a
    Run Keyword    ${name}

H13 Loop Over Known List After Nested Suite Dict Patched With Runtime Value
    ${names}    Create List    Red    Blue
    Patch Nested Table Entry    first
    FOR    ${color}    IN    @{names}
        Run Keyword    Step ${color}
    END

H14 Loop Over Known List After Suite Dict Item Patched With Runtime Value
    ${names}    Create List    Red    Blue
    ${data}    Stub Text
    Set To Dictionary    ${TABLE}[first]    data    ${data}
    FOR    ${color}    IN    @{names}
        Run Keyword    Step ${color}
    END

H15 Known Name Kept After Nested Suite Dict Patched In Runtime Branch
    ${name}    Set Variable    Step Green
    ${flag}    Stub Flag
    IF    ${flag}
        Patch Nested Table Entry    first
    END
    Run Keyword    ${name}

*** Variables ***
&{TABLE}          first=&{FIRST_ENTRY}
&{FIRST_ENTRY}    data=x    other=y
${SHARED_MODE}    Upper

*** Keywords ***
Use Item With Library Calls
    [Arguments]    ${item}
    ${low}    Convert To Lower Case    ${item}
    ${noise}    Stub Text
    Stub Action    ${low}    ${noise}

Reassign Suite Level Name Locally
    ${SHARED_MODE}    Convert To Lower Case    ${SHARED_MODE}
    Stub Action    ${SHARED_MODE}

Return Runtime Flag
    ${value}    Stub Flag
    RETURN    ${value}

Loop Over Items
    [Arguments]    ${items}
    ${seen}    Stub Text
    FOR    ${item}    IN    @{items}
        Should Not Contain    ${seen}    ${item}
    END

Assert In Known Loop
    ${seen}    Stub Text
    FOR    ${item}    IN    a    b
        Should Not Contain    ${seen}    ${item}
    END

Library Call In Runtime Loop
    [Arguments]    ${items}
    ${seen}    Stub Text
    FOR    ${item}    IN    @{items}
        Stub Action    ${seen}    ${item}
    END

Assert Without Loop
    ${seen}    Stub Text
    Should Not Contain    ${seen}    a

Assert On Known Values
    Should Not Contain    abc    x

Patch Nested Table Entry
    [Arguments]    ${key}
    ${data}    Stub Text
    Set To Dictionary    ${TABLE.${key}}    data    ${data}

Loop And Reassign Items
    [Arguments]    ${items}
    FOR    ${item}    IN    @{items}
        ${item}    Convert To Upper Case    ${item}
        Stub Action    ${item}
    END

Login Like Keyword
    [Arguments]    ${item}    ${secret}    ${mode}=${SHARED_MODE}
    ${SHARED_MODE}    Convert To Lower Case    ${SHARED_MODE}
    ${where}    Set Variable    ${item}
    IF    '${SHARED_MODE}' == 'upper'
        ${where}    Stub Text
    END
    Stub Action    ${where}    ${secret}    ${mode}

Call Step By Catenate
    [Arguments]    ${color}
    ${target}    Catenate    Step    ${color}
    ${result}    Run Keyword    ${target}
    RETURN    ${result}

Dispatch With Runtime Arguments
    [Arguments]    ${target}
    ${rest}    Stub Parts
    Run Keyword    ${target}    @{rest}

Step Red
    [Arguments]    @{a}    &{k}
    No Operation

Step Blue
    [Arguments]    @{a}    &{k}
    No Operation

Step Green
    [Arguments]    @{a}    &{k}
    No Operation
