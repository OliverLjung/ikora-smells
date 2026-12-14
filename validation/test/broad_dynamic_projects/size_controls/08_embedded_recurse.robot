*** Test Cases ***
08_embedded_recurse
    Take 6 Steps
*** Keywords ***
Take ${n:\d+} Steps
    ${n}    Convert To Integer    ${n}
    IF    $n > 0
        ${next}    Evaluate    $n - 1
        Take ${next} Steps
    END
