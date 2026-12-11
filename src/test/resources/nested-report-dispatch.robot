*** Settings ***
Library    Collections
Library    OperatingSystem

*** Test Cases ***
Nested Cleanup Before Dictionary Dispatch
    ${item}    Build Item
    Run Keyword    ${item}[target]

Known Conditional Import
    Run Keyword If    ${True}    Import Variables    ${CURDIR}/red.py
    ...    ELSE    Import Variables    ${CURDIR}/does-not-exist.py
    Run Keyword    ${TARGET}

Runtime Conditional With Two Known Imports
    ${flag}    Get Environment Variable    IKORA_TEST_FLAG    sample
    Run Keyword If    $flag    Import Variables    ${CURDIR}/red.py
    ...    ELSE    Import Variables    ${CURDIR}/blue.py
    Run Keyword    ${TARGET}

Unless Import Behind Status
    ${success}    Run Keyword And Return Status    Run Keyword Unless    ${False}
    ...    Import Variables    ${CURDIR}/blue.py
    Run Keyword    ${TARGET}

Nested Return Through Two Cleanup Blocks
    ${item}    First Item
    Run Keyword    ${item}[target]

Inner Break Through Try Preserves Outer Progress
    ${target}    Set Variable    Step Red
    FOR    ${outer}    IN    first    second
        FOR    ${inner}    IN    a    b
            TRY
                BREAK
                ${target}    Get Environment Variable    IKORA_NEVER_READ    missing
            FINALLY
                Log    inner cleanup
            END
        END
        Run Keyword    ${target}
        ${target}    Set Variable    Step Blue
    END

*** Keywords ***
Build Item
    ${item}    Create Dictionary    target=Missing Initially
    TRY
        TRY
            RETURN    ${item}
        FINALLY
            Set To Dictionary    ${item}    target=Step Red
        END
    FINALLY
        Set To Dictionary    ${item}    target=Step Blue
    END

First Item
    ${item}    Create Dictionary    target=Missing Initially
    TRY
        FOR    ${outer}    IN    first    second
            FOR    ${inner}    IN    a    b
                TRY
                    RETURN    ${item}
                FINALLY
                    Set To Dictionary    ${item}    target=Step Red
                END
            END
        END
    FINALLY
        Set To Dictionary    ${item}    target=Step Blue
    END

Step Red
    No Operation

Step Blue
    No Operation

*** Test Cases ***
Dead Dispatch After Nested Continue
    ${runtime}    Get Environment Variable    IKORA_PROBE_CASE    sample
    FOR    ${outer}    IN    x    y
        FOR    ${name}    IN    Step Red    Step Blue
            TRY
                IF    '${name}' == 'Step Red'
                    CONTINUE
                    Run Keyword    ${runtime}
                END
                Run Keyword    ${name}
            FINALLY
                Log    cleanup
            END
        END
    END

Conditional Import May Be Skipped
    ${flag}    Get Environment Variable    IKORA_TEST_FLAG    sample
    Run Keyword If    $flag    Import Variables    ${CURDIR}/red.py
    Run Keyword    ${TARGET}

Unknown Inner Iterable Can Skip Return
    ${item}    Maybe Get Item
    Run Keyword    ${item}[target]

*** Keywords ***
Maybe Get Item
    ${value}    Get Environment Variable    IKORA_STEPS    []
    ${items}    Evaluate    list($value)
    ${known}    Create Dictionary    target=Step Red
    ${unknown}    Create Dictionary    target=${value}
    TRY
        FOR    ${outer}    IN    first    second
            FOR    ${inner}    IN    @{items}
                RETURN    ${known}
            END
        END
        RETURN    ${unknown}
    FINALLY
        Log    cleanup
    END

*** Test Cases ***
Conditional Import Inside Nested Return And Cleanup
    ${item}    Imported Item    ${CURDIR}/blue.py
    Run Keyword    ${item}[target]

*** Keywords ***
Imported Item
    [Arguments]    ${path}
    ${item}    Create Dictionary    target=Missing Initially
    TRY
        FOR    ${outer}    IN    a    b
            FOR    ${inner}    IN    x    y
                TRY
                    ${ok}    Run Keyword And Return Status    Run Keyword If    ${True}
                    ...    Import Variables    ${path}
                    RETURN    ${item}
                FINALLY
                    Set To Dictionary    ${item}    target=${TARGET}
                END
            END
        END
    FINALLY
        Log    outer cleanup
    END

*** Test Cases ***
Skipped Import Keeps File Based Dispatch
    Run Keyword If    ${False}    Import Variables    ${CURDIR}/not-present.py
    ${text}    Get File    ${CURDIR}/dispatch.json
    ${data}    Evaluate    json.loads($text)    modules=json
    Run Keyword    ${data}[target]

