"""Common Indian given names and surnames, combined into made-up people.

UPI often shows a person's name, not a shop's. These teach the model what a person looks like.
"""
import random

FIRST = """aarav aditi aditya ajay akash akhil akshay amar amit amrita anand ananya anil anita anjali ankit anusha
aparna archana arjun arun arvind asha ashish ashok ashwin avinash ayesha balaji bhargav bhaskar bhavana chandra
charan chetan daniel deepa deepak deepika dev dhruv dinesh divya durga eswar farhan fatima ganesh gaurav gayatri geeta
girish gopal govind hari harini harish harsha hemant imran indira irfan isha jagadish jagan jaya jayesh john joseph
jyoti kailash kalyan kamal karan karthik kavitha keerthi kiran kishore krishna kunal lakshman lalitha lavanya leela
lokesh madhavi madhu mahesh manish manoj meena meghana mohammed mohan mounika mukesh murali nagaraj nandini narayan
naresh naveen neha nikhil nikita nisha nitin padma pallavi pankaj pavan pooja prabhakar pradeep prakash pramod prasad
prashant praveen preeti priya priyanka rachana radha raghu rahul raj raja rajesh rajeev raju rakesh ram ramesh ramya
rani ravi rekha revathi ritu rohan rohit roshni sachin sahil sai salman sameer sandeep sandhya sangeeta sanjay santosh
sarita satish saurabh savita shalini shankar sharath shashi shilpa shiva shreya shruti shyam siddharth sindhu sita
sneha sonali soumya sravani sridhar srikanth srinivas subash sudha sudhir suma sunil sunita suresh surya sushma swapna
swathi tanvi tarun tejas uday uma usha vaishnavi vamshi vani varun vasanth venkat venkatesh vidya vijay vikas vikram
vinay vinod vishal vivek yash yogesh zainab""".split()

LAST = """agarwal ahmed akhtar ali ansari babu bajaj banerjee basu begum bhat bhatt biswas bora bose chakraborty
chandran chatterjee chaudhary chauhan chopra chowdhury das dasgupta desai deshmukh deshpande dey dubey dutta fernandes
gandhi ghosh gill goel goud gowda gupta hazarika hegde hussain iyer jadhav jain jha joshi kadam kalita kamble kapoor
kaur khan khanna kulkarni kumar kumari kurian lal mahajan malhotra malik mathew mehra mehta menon mishra mohanty mondal
more mukherjee murthy nadar naidu naik nair nambiar narang nayak pandey pandit parmar patel pathak patil pawar pillai
prasad qureshi raghavan rajan rajput ram rana rao rathod rathore raut reddy roy saha sahu saini sarkar sawant saxena
sen seth shah shaikh sharma shetty shinde shukla siddiqui singh sinha solanki soni srivastava sultana tandon thakur
thomas tiwari trivedi varghese varma verma vyas yadav""".split()

PATTERNS = ("{f} {l}", "{f} {l}", "{f} {l}", "{l} {f}", "{f} {g} {l}", "{f} {i}", "{i} {f} {l}", "{f} {g}", "mr {f} {l}", "{f}")


def people(count: int, seed: int, held_out: bool) -> list[str]:
    """Made-up people. The held-out ones share no name with the others, so they are a fair test."""
    def share(names: list[str]) -> list[str]:
        return [n for i, n in enumerate(sorted(set(names))) if (i % 4 == 0) == held_out]
    first, last, rng = share(FIRST), share(LAST), random.Random(seed)
    made: set[str] = set()
    while len(made) < count:
        made.add(rng.choice(PATTERNS).format(
            f=rng.choice(first), g=rng.choice(first), l=rng.choice(last), i=rng.choice("abcdghjkmnprstv")))
    return sorted(made)
