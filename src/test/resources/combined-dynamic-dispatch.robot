*** Settings ***
Library    Collections

*** Test Cases ***
Branch Lists Carry Loop State
    ${flag}    Get Time
    ${names}    Create List
    IF    $flag
        Append To List    ${names}    Step Red
    ELSE
        Append To List    ${names}    Step Blue
    END
    FOR    ${item}    IN    @{names}
        ${target}    Set Variable    ${item}
        BREAK
    END
    Run Keyword    ${target}

Returned Branch Lists Feed Enumerate
    ${flag}    Get Time
    ${steps}    Choose Steps    ${flag}
    FOR    ${i}    ${step}    IN ENUMERATE    @{steps}
        IF    $i > 0
            Log    extra step
            CONTINUE
        END
        Run Keyword    ${step}[target]
    END

While Break Before Conditional Return
    ${flag}    Get Time
    ${item}    Choose Item    ${flag}
    Run Keyword    ${item}[target]

Python Import Behind Helper And Loop
    Load Names    ${CURDIR}/names.py
    FOR    ${target}    IN    @{NAMES}
        IF    False
            Log    never skip
            CONTINUE
        END
        Run Keyword    ${target}
    END

Imported Data Returned And Iterated
    ${names}    Import And Return    ${CURDIR}/names.py
    FOR    ${target}    IN    @{names}
        Run Keyword    ${target}
    END

*** Keywords ***
Choose Steps
    [Arguments]    ${flag}
    ${red}    Create Dictionary    target=Step Red
    ${blue}    Create Dictionary    target=Step Blue
    IF    $flag
        ${all}    Create List    ${red}
        RETURN    ${all}
    ELSE
        ${all}    Create List    ${blue}
        RETURN    ${all}
    END

Choose Item
    [Arguments]    ${flag}
    WHILE    True    limit=2
        ${item}    Create Dictionary    target=Step Blue
        BREAK
    END
    IF    $flag
        RETURN    ${item}
    END
    RETURN    ${item}

Load Names
    [Arguments]    ${path}
    Import Variables    ${path}

Import And Return
    [Arguments]    ${path}
    Import Variables    ${path}
    RETURN    ${NAMES}

Step Red
    No Operation

Step Blue
    No Operation

*** Variables ***
&{ENTRY}    target=Step Red    aux=before    tag=before
@{ENTRIES}    ${ENTRY}

*** Test Cases ***
Returned Alternatives Forwarded To Helper
    ${flag}    Get Time
    ${steps}    Choose Steps    ${flag}
    Run Steps    ${steps}

Nested Data Through Missing Call And Runtime Write
    ${runtime}    Get Time
    FOR    ${entry}    IN    @{ENTRIES}
        ${missing}    Set Variable    Missing Setup Keyword
        Run Keyword    ${missing}    ${entry}
        ${unused}    Evaluate    $runtime[0]
        Set To Dictionary    ${entry}    aux    ${runtime}    tag    updated
        IF    $runtime
            Run Keyword    ${entry}[target]
        END
    END

*** Keywords ***
Run Steps
    [Arguments]    ${steps}
    FOR    ${step}    IN    @{steps}
        Run Keyword    ${step}[target]
    END

*** Test Cases ***
Loop Can Leave A Runtime Name
    ${target}    Get Time
    ${flag}    Get Time
    ${names}    Create List
    IF    $flag
        Append To List    ${names}    Step Red
    END
    FOR    ${item}    IN    @{names}
        ${target}    Set Variable    ${item}
        BREAK
    END
    Run Keyword    ${target}

Unknown Import Path In Helper
    ${path}    Get Time
    Load Names    ${path}
    FOR    ${target}    IN    @{NAMES}
        Run Keyword    ${target}
    END

*** Settings ***
Library    OperatingSystem
Variables    table.yaml

*** Test Cases ***
Conditional Helper Imports
    ${flag}    Get Time
    Import Choice    ${flag}
    FOR    ${target}    IN    @{NAMES}
        Run Keyword    ${target}
    END

Numeric Runtime Condition And Container Return
    ${runtime}    Get Environment Variable    IKORA_SAMPLE    sample
    ${count}    Get Length    ${runtime}
    ${item}    Build Item    ${count}
    Run Keyword    ${item}[target]

File Values Through Missing Wrapped Call
    ${runtime}    Get Environment Variable    IKORA_SAMPLE    sample
    ${missing}    Set Variable    Missing Setup Keyword
    Run Keyword And Ignore Error    ${missing}    ${runtime}
    FOR    ${suffix}    IN    x_Red    x_Blue
        IF    $runtime
            Run Keyword    ${prefix} ${suffix.replace('x_', '')}
        END
    END

*** Keywords ***
Import Choice
    [Arguments]    ${flag}
    IF    $flag
        Import Variables    ${CURDIR}/red.py
    ELSE
        Import Variables    ${CURDIR}/blue.py
    END

Build Item
    [Arguments]    ${count}
    ${item}    Create Dictionary    target=Step Red
    IF    $count > 2
        RETURN    ${item}
    END
    RETURN    ${item}


*** Test Cases ***
Try Join Before Conditional Return
    ${runtime}    Get Environment Variable    IKORA_SAMPLE    sample
    ${item}    Build With Cleanup    ${runtime}
    Run Keyword    ${item}[target]

*** Keywords ***
Build With Cleanup
    [Arguments]    ${runtime}
    ${item}    Create Dictionary    target=Step Blue
    TRY
        ${unused}    Evaluate    $runtime[0]
    EXCEPT
        Log    unavailable input
    FINALLY
        Log    done
    END
    IF    $runtime
        RETURN    ${item}
    END
    RETURN    ${item}
