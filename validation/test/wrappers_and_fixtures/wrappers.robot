*** Settings ***
Library    OperatingSystem
Library    Collections
*** Test Cases ***
Environment default target
    Run Keyword    %{IKORA_PROBE_MISSING=Right Target}

Builtin choose first item
    @{x}    Create List    Right Target    Wrong
    ${result}    Evaluate    next(iter($x))
    Run Keyword    ${result}

Boolean or string target
    ${x}    Evaluate    '' or 'Right Target'
    Run Keyword    ${x}

Boolean and string target
    ${x}    Evaluate    True and 'Right Target'
    Run Keyword    ${x}

Inline python indexing target
    Run Keyword    ${{["Wrong", "Right Target"][1]}}

Wrap dictionary dispatch
    &{x}    Create Dictionary    target=Right Target
    Dispatch Mapping    &{x}

Repeat evaluated target
    ${target}    Evaluate    "right target".title()
    Repeat Keyword    1    ${target}

Wait evaluated target
    ${target}    Evaluate    "right target".title()
    Wait Until Keyword Succeeds    1 sec    100 ms    ${target}

Teardown evaluated target
    [Teardown]    Run Keyword    ${{"Right " + "Target"}}
    No Operation

Setup evaluated target
    [Setup]    Run Keyword    ${{"Right " + "Target"}}
    No Operation

Nested loop dynamic
    @{x}    Create List    Right Target
    FOR    ${items}    IN    ${x}
        FOR    ${name}    IN    @{items}
            Run Keyword    ${name}
        END
    END

*** Keywords ***
Right Target
    No Operation
Dispatch Mapping
    [Arguments]    &{options}
    Run Keyword    ${options}[target]
Dispatch Positional
    [Arguments]    @{values}
    Run Keyword    @{values}
Return Pair
    RETURN    Right Target    Wrong
