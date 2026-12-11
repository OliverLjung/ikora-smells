*** Settings ***
Library    Collections
Library    OperatingSystem

*** Test Cases ***
Conditional Return Inside Try
    ${flag}    Get Environment Variable    IKORA_PROBE_FLAG    default
    ${item}    Choose Item    ${flag}
    Run Keyword    ${item}[target]

Finally Mutates An Early Return
    ${item}    Prepare Item
    Run Keyword    ${item}[target]

Except Returns Same Container
    ${flag}    Get Environment Variable    IKORA_PROBE_FLAG    default
    ${item}    Recover Item    ${flag}
    Run Keyword    ${item}[target]

Direct Wrapped Import Then Loop
    Run Keyword    Import Variables    ${CURDIR}/steps.py
    FOR    ${step}    IN    @{STEPS}
        Run Keyword    ${step}
    END

Status Wrapped Import Through Helper
    ${ok}    Run Keyword And Return Status    Read Steps    ${CURDIR}/steps.py
    FOR    ${step}    IN    @{STEPS}
        Run Keyword    ${step}
    END

Nested Loops Over Branch Built Lists
    ${flag}    Get Environment Variable    IKORA_PROBE_FLAG    default
    ${rows}    Create List
    ${red}    Create List    Step Red
    ${blue}    Create List    Step Blue
    IF    $flag
        Append To List    ${rows}    ${red}
    ELSE
        Append To List    ${rows}    ${blue}
    END
    FOR    ${row}    IN    @{rows}
        FOR    ${i}    ${step}    IN ENUMERATE    @{row}
            IF    $i > 0
                Log    extra item
                CONTINUE
            END
            Run Keyword    ${step}
        END
    END

*** Keywords ***
Choose Item
    [Arguments]    ${flag}
    ${item}    Create Dictionary    target=Step Red
    TRY
        IF    $flag
            RETURN    ${item}
        END
    FINALLY
        Log    cleanup
    END
    RETURN    ${item}

Prepare Item
    ${item}    Create Dictionary    target=Missing Until Cleanup
    TRY
        RETURN    ${item}
    FINALLY
        Set To Dictionary    ${item}    target=Step Blue
    END

Recover Item
    [Arguments]    ${flag}
    ${item}    Create Dictionary    target=Step Red
    TRY
        Evaluate    $flag[0]
        RETURN    ${item}
    EXCEPT
        RETURN    ${item}
    END

Read Steps
    [Arguments]    ${path}
    Import Variables    ${path}

Step Red
    No Operation

Step Blue
    No Operation

*** Test Cases ***
Except Can Return A Runtime Target
    ${flag}    Get Environment Variable    IKORA_PROBE_FLAG    default
    ${item}    Recover Different Item    ${flag}
    Run Keyword    ${item}[target]

Wrapped Unknown Import Path
    ${path}    Get Time
    ${ok}    Run Keyword And Return Status    Read Steps    ${path}
    Run Keyword    ${STEPS}[0]

Nested List Can Contain A Runtime Name
    ${value}    Get Time
    ${rows}    Create List
    ${known}    Create List    Step Red
    ${unknown}    Create List    ${value}
    IF    $value
        Append To List    ${rows}    ${known}
    ELSE
        Append To List    ${rows}    ${unknown}
    END
    FOR    ${row}    IN    @{rows}
        FOR    ${step}    IN    @{row}
            Run Keyword    ${step}
        END
    END

*** Keywords ***
Recover Different Item
    [Arguments]    ${flag}
    ${item}    Create Dictionary    target=Step Red
    TRY
        Evaluate    $flag[0]
        RETURN    ${item}
    EXCEPT
        ${fallback}    Create Dictionary    target=${flag}
        RETURN    ${fallback}
    END

*** Test Cases ***
Wrapped Import With Try Return And Nested Loops
    ${flag}    Get Environment Variable    IKORA_PROBE_FLAG    default
    ${rows}    Read Rows    ${CURDIR}/steps.py    ${flag}
    FOR    ${row}    IN    @{rows}
        FOR    ${step}    IN    @{row}
            Run Keyword    ${step}
        END
    END

Finally Appends To Returned List
    ${steps}    Prepare List
    Run Keyword    ${steps}[0]

*** Keywords ***
Read Rows
    [Arguments]    ${path}    ${flag}
    Run Keyword    Read Steps    ${path}
    TRY
        IF    $flag
            ${rows}    Create List    ${STEPS}
            RETURN    ${rows}
        END
        ${one}    Create List    Step Blue
        ${rows}    Create List    ${one}
        RETURN    ${rows}
    FINALLY
        Log    finished
    END

Prepare List
    ${steps}    Create List
    TRY
        RETURN    ${steps}
    FINALLY
        Append To List    ${steps}    Step Blue
    END
