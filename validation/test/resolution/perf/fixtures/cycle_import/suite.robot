*** Settings ***
Resource         left.resource
Resource         right.resource
Resource         one_way.resource
Resource         leaf.resource

*** Test Cases ***
Y1 First Test Uses Cyclic Resources
    Left Step    a
    Log    done

Y2 Second Test Uses Cyclic Resources
    Right Step    b
    Log    done

Y3 Control Uses One Way Resources
    Base Step    c
    Log    done
