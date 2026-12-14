*** Settings ***
Library    Collections
Library    String
Library    OperatingSystem
*** Test Cases ***
List reverse
    @{x}    Create List    Wrong    Right Target
    Reverse List    ${x}
    Run Keyword    ${x}[0]

List remove index
    @{x}    Create List    Wrong    Right Target
    Remove From List    ${x}    0
    Run Keyword    ${x}[0]

List insert at index
    @{x}    Create List    Wrong
    Insert Into List    ${x}    0    Right Target
    Run Keyword    ${x}[0]

List sort
    @{x}    Create List    Wrong    Right Target
    Sort List    ${x}
    Run Keyword    ${x}[0]

Dictionary remove
    &{x}    Create Dictionary    a=Wrong    b=Right Target
    Remove From Dictionary    ${x}    a
    ${k}    Get Dictionary Keys    ${x}
    Run Keyword    ${x}[${k}[0]]

Dictionary update
    &{x}    Create Dictionary    a=Wrong
    &{y}    Create Dictionary    a=Right Target
    Set To Dictionary    ${x}    &{y}
    Run Keyword    ${x}[a]

String title case
    ${name}    Convert To Title Case    right target
    Run Keyword    ${name}

String lower case
    ${name}    Convert To Lower Case    RIGHT TARGET
    Run Keyword    ${name}

String remove
    ${name}    Remove String    xxxRight Targetxxx    xxx
    Run Keyword    ${name}

String fetch substring
    ${name}    Get Substring    --Right Target++    2    -2
    Run Keyword    ${name}

String fetch lines
    ${name}    Get Line    Wrong\nRight Target    1
    Run Keyword    ${name}

String replace regex
    ${name}    Replace String Using Regexp    Right Wrong    Wrong    Target
    Run Keyword    ${name}

Expression integer cast
    ${name}    Evaluate    ['Wrong', 'Right Target'][int('1')]
    Run Keyword    ${name}

Expression min
    ${name}    Evaluate    min(['Right Target', 'Wrong'])
    Run Keyword    ${name}

Expression list reverse
    ${name}    Evaluate    list(reversed(['Right Target', 'Wrong']))[1]
    Run Keyword    ${name}

Expression set membership
    ${name}    Set Variable If    'a' in {'a', 'b'}    Right Target    Wrong
    Run Keyword    ${name}

Expression inline concatenation
    ${name}    Set Variable    ${{'Right' + ' Target'}}
    Run Keyword    ${name}

Indirect variable environment
    [Teardown]    Remove Environment Variable    IKORA_PROBE_NAME
    Set Environment Variable    IKORA_PROBE_NAME    Right Target
    Run Keyword    %{IKORA_PROBE_NAME}

List contains target via for
    @{values}    Create List    Wrong    Right Target
    FOR    ${n}    IN    @{values}
        IF    $n == "Right Target"
            Run Keyword    ${n}
        END
    END

*** Keywords ***
Right Target
    No Operation
